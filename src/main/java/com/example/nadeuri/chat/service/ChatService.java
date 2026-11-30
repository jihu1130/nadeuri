package com.example.nadeuri.chat.service;

import com.example.nadeuri.chat.domain.ChatMessage;
import com.example.nadeuri.chat.domain.ChatMessageRevision;
import com.example.nadeuri.chat.dto.ChatMemberView;
import com.example.nadeuri.chat.dto.ChatMessageView;
import com.example.nadeuri.chat.dto.ChatRevisionView;
import com.example.nadeuri.chat.dto.ChatTypist;
import com.example.nadeuri.chat.exception.NotParticipantException;
import com.example.nadeuri.chat.domain.ChatMessageMention;
import com.example.nadeuri.chat.repository.ChatMessageMentionRepository;
import com.example.nadeuri.chat.repository.ChatMessageRepository;
import com.example.nadeuri.chat.repository.ChatMessageRevisionRepository;
import com.example.nadeuri.gathering.domain.ChatNotify;
import com.example.nadeuri.gathering.domain.Gathering;
import com.example.nadeuri.gathering.domain.Participant;
import com.example.nadeuri.gathering.repository.GatheringRepository;
import com.example.nadeuri.gathering.repository.ParticipantRepository;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.notification.dto.NotificationChanged;
import com.example.nadeuri.report.dto.ChatMessageRemoved;
import com.example.nadeuri.user.domain.UserBlock;
import com.example.nadeuri.user.repository.UserBlockRepository;
import com.example.nadeuri.user.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 모임 채팅. 그 모임의 참여 기록(주최자 포함)이 있는 회원만 읽고 쓸 수 있다.
 * 참여를 취소하면 그때부터 읽지도 쓰지도 못한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatService {

    public static final int PAGE_SIZE = 50;

    private final ChatMessageRepository repository;
    private final ChatMessageRevisionRepository revisionRepository;
    private final ChatMessageMentionRepository mentionRepository;
    private final ParticipantRepository participantRepository;
    private final UserRepository userRepository;
    private final GatheringRepository gatheringRepository;
    private final UserBlockRepository blockRepository;
    private final ApplicationEventPublisher events;

    /** 주소의 모임 UUID → DB 순번 id. 없는 모임이면 null */
    public Long gatheringIdOf(UUID publicId) {
        return gatheringRepository.findByPublicId(publicId.toString()).map(Gathering::getId).orElse(null);
    }

    /** 회원의 공개 UUID (채팅 화면에서 "내 메시지"를 가려낼 때) */
    public String userPublicId(Long userId) {
        return userRepository.findById(userId).map(User::getPublicId).orElse(null);
    }

    /** "입력 중" 표시에 쓰는 회원 공개 UUID와 닉네임. 탈퇴했으면 null */
    public ChatTypist typist(Long userId) {
        return userRepository.findById(userId)
                .map(u -> new ChatTypist(u.getPublicId(), u.getNickname()))
                .orElse(null);
    }

    public boolean canChat(Long gatheringId, Long userId) {
        return userId != null && participantRepository.existsByGatheringIdAndUserId(gatheringId, userId);
    }

    /** 지금 채팅할 수 있는 회원 id들. 참여를 취소한 사람에게 새 메시지가 가지 않게 보낼 때마다 확인한다 */
    public Set<Long> members(Long gatheringId) {
        return new HashSet<>(participantRepository.findUserIdsByGatheringId(gatheringId));
    }

    /**
     * 채팅방 참여자 목록 (@멘션 자동완성용). 닉네임 가나다순.
     * @throws NotParticipantException 참여자가 아님
     */
    public List<ChatMemberView> memberViews(Long gatheringId, Long userId) {
        checkCanChat(gatheringId, userId);
        Set<Long> blocked = blockRepository.findBlockedIds(userId);
        return userRepository.findAllById(participantRepository.findUserIdsByGatheringId(gatheringId)).stream()
                .map(u -> new ChatMemberView(u.getPublicId(), u.getNickname(), u.getTag(), u.getProfileImageUrl(),
                        blocked.contains(u.getId())))
                .sorted(Comparator.comparing(ChatMemberView::nickname))
                .toList();
    }

    /** 이 방에서 어디까지 읽었는지 (메시지 id). 참여자가 아니면 0 */
    public long readId(Long gatheringId, Long userId) {
        return participantRepository.findByGatheringIdAndUserId(gatheringId, userId)
                .map(Participant::getChatReadId).orElse(0L);
    }

    /**
     * messageId까지 읽었다고 적는다. 방의 마지막 메시지보다 큰 번호는 마지막 메시지로 본다
     * (아직 오지 않은 메시지를 미리 읽은 것으로 만들지 못하게).
     * @return 읽은 위치가 앞으로 갔으면 true
     */
    @Transactional
    public boolean markRead(Long gatheringId, Long userId, long messageId) {
        long last = repository.findLastId(gatheringId);
        return participantRepository.markChatRead(gatheringId, userId, Math.min(messageId, last)) == 1;
    }

    /**
     * 채팅방 위에 고정한 메시지. 없거나, 지워졌거나, 보는 사람이 차단한 사람의 글이면 null.
     * @throws NotParticipantException 참여자가 아님
     */
    public ChatMessageView pinned(Long gatheringId, Long userId) {
        checkCanChat(gatheringId, userId);
        Long id = gatheringRepository.findById(gatheringId).map(Gathering::getPinnedMessageId).orElse(null);
        ChatMessage m = id == null ? null : repository.findById(id).orElse(null);
        if (m == null || m.isDeleted() || blockRepository.existsById(new UserBlock.Key(userId, m.getUserId()))) return null;
        return withMentions(List.of(view(m, List.of()))).get(0);
    }

    /**
     * 메시지 고정 (모임장만, 방마다 하나. 새로 고정하면 바뀐다).
     * @throws NotParticipantException  참여자가 아님
     * @throws IllegalArgumentException 모임장이 아니거나, 이 방에 없는·지운 메시지
     */
    @Transactional
    public ChatMessageView pin(Long gatheringId, Long userId, Long messageId) {
        checkHost(gatheringId, userId);
        ChatMessage m = messageIn(gatheringId, messageId);
        if (m.isDeleted()) {
            throw new IllegalArgumentException("삭제된 메시지는 고정할 수 없어요.");
        }
        ChatMessageView v = withMentions(List.of(view(m, List.of()))).get(0);
        gatheringRepository.changePinned(gatheringId, m.getId());
        return v;
    }

    /** 고정 해제 (모임장만) */
    @Transactional
    public void unpin(Long gatheringId, Long userId) {
        checkHost(gatheringId, userId);
        gatheringRepository.changePinned(gatheringId, null);
    }

    private void checkHost(Long gatheringId, Long userId) {
        checkCanChat(gatheringId, userId);
        if (!userId.equals(participantRepository.findHostId(gatheringId).orElse(null))) {
            throw new IllegalArgumentException("메시지 고정은 모임장만 할 수 있어요.");
        }
    }

    /** 메시지를 쓴 사람을 차단한 회원들 */
    public Set<Long> blockersOfAuthor(Long gatheringId, Long messageId) {
        return blockRepository.findBlockerIds(messageIn(gatheringId, messageId).getUserId());
    }

    /**
     * 신고하려는 메시지 (참여자만, 지운 메시지 제외).
     * @throws NotParticipantException  참여자가 아님
     * @throws IllegalArgumentException 없거나 지운 메시지
     */
    public ChatMessage readable(Long userId, Long messageId) {
        ChatMessage m = repository.findById(messageId).filter(x -> !x.isDeleted())
                .orElseThrow(() -> new IllegalArgumentException("메시지를 찾을 수 없어요."));
        checkCanChat(m.getGatheringId(), userId);
        return m;
    }

    /** 신고 처리: 메시지 지우기. 이미 지웠으면 false */
    @Transactional
    public boolean removeByAdmin(Long messageId) {
        ChatMessage m = repository.findById(messageId).filter(x -> !x.isDeleted()).orElse(null);
        if (m == null) return false;
        Long gatheringId = m.getGatheringId();
        m.delete();
        revisionRepository.deleteAllByMessageId(messageId);
        mentionRepository.deleteAllByMessageId(messageId);
        gatheringRepository.unpinIf(gatheringId, messageId);
        events.publishEvent(new ChatMessageRemoved(gatheringId, messageId));
        return true;
    }

    /** 이 사람을 차단한 회원들 (그 사람들에게는 메시지·입력 중·알림을 보내지 않는다) */
    public Set<Long> blockersOf(Long userId) {
        return blockRepository.findBlockerIds(userId);
    }

    /** 이 방의 알림 설정 */
    public ChatNotify notifyLevel(Long gatheringId, Long userId) {
        return participantRepository.findByGatheringIdAndUserId(gatheringId, userId)
                .map(Participant::getChatNotify).orElse(ChatNotify.ALL);
    }

    /** @throws NotParticipantException 참여자가 아님 */
    @Transactional
    public void changeNotify(Long gatheringId, Long userId, ChatNotify notify) {
        if (userId == null || participantRepository.changeChatNotify(gatheringId, userId, notify) == 0) {
            throw new NotParticipantException();
        }
        events.publishEvent(new NotificationChanged(userId, null));   // 종 숫자를 다시 센다
    }

    private void checkCanChat(Long gatheringId, Long userId) {
        if (!canChat(gatheringId, userId)) {
            throw new NotParticipantException();
        }
    }

    /**
     * 최근 메시지 (beforeId가 없으면 가장 최근부터), 화면에 그리기 좋게 오래된 순으로 돌려준다.
     * @throws NotParticipantException 참여자가 아님
     */
    public List<ChatMessageView> history(Long gatheringId, Long userId, Long beforeId) {
        checkCanChat(gatheringId, userId);
        List<ChatMessageView> latestFirst = repository.findBefore(gatheringId, userId,
                beforeId == null ? Long.MAX_VALUE : beforeId, PageRequest.of(0, PAGE_SIZE));
        List<ChatMessageView> result = new ArrayList<>(latestFirst);
        Collections.reverse(result);
        return withMentions(result);
    }

    /** afterId 다음 메시지들 (다시 연결됐을 때 빠진 것 채우기) */
    public List<ChatMessageView> since(Long gatheringId, Long userId, long afterId) {
        checkCanChat(gatheringId, userId);
        return withMentions(repository.findAfter(gatheringId, userId, afterId, PageRequest.of(0, PAGE_SIZE * 4)));
    }

    @Transactional
    public ChatMessageView send(Long gatheringId, Long userId, String content) {
        return send(gatheringId, userId, content, List.of());
    }

    /**
     * 메시지 저장. 앞뒤 공백을 지우고 1~500자만 받는다.
     * picked는 자동완성에서 고른 사람들의 공개 UUID (닉네임이 같은 사람이 여럿일 때 누구를 불렀는지 가린다).
     * @throws NotParticipantException  참여자가 아님
     * @throws IllegalArgumentException 빈 메시지 또는 너무 긴 메시지
     */
    @Transactional
    public ChatMessageView send(Long gatheringId, Long userId, String content, Collection<String> picked) {
        checkCanChat(gatheringId, userId);
        ChatMessage m = repository.save(new ChatMessage(gatheringId, userId, checkText(content)));
        return view(m, saveMentions(m, picked));
    }

    /**
     * 글에서 "@닉네임" 또는 "@닉네임#1234"를 찾아 실제로 부른 참여자 id를 정한다 (보낸 사람 자신은 빼고).
     * - "@" 앞이 글의 처음이거나 공백일 때만, 그 자리에서 가장 긴 것으로 맞춘다 (화면 강조와 같은 규칙)
     * - 번호가 있으면 닉네임과 번호가 모두 맞는 사람만
     * - 후보가 한 명이면 그 사람, 여럿이면 그중 자동완성에서 고른(picked) 사람이 딱 한 명일 때만 그 사람
     *   (누구인지 알 수 없으면 아무도 부르지 않는다: 이름이 같다고 함께 불리지 않게)
     */
    Set<Long> resolveMentions(Long gatheringId, Long senderId, String text, Collection<String> picked) {
        Set<Long> result = new LinkedHashSet<>();
        if (text == null || text.indexOf('@') < 0) return result;
        // 보낸 사람도 후보에 넣어 둬야 "@하늘#내번호"가 이름이 같은 다른 사람을 부르지 않는다
        Map<String, List<User>> byName = new HashMap<>();
        Map<String, List<User>> byHandle = new HashMap<>();
        for (User u : userRepository.findAllById(participantRepository.findUserIdsByGatheringId(gatheringId))) {
            if (u.getNickname() == null || u.getNickname().isEmpty()) continue;
            byName.computeIfAbsent(u.getNickname(), k -> new ArrayList<>()).add(u);
            byHandle.computeIfAbsent(u.getNickname() + "#" + u.getTag(), k -> new ArrayList<>()).add(u);
        }
        Set<String> pickedIds = picked == null ? Set.of() : new HashSet<>(picked);
        for (int i = text.indexOf('@'); i >= 0; i = text.indexOf('@', i + 1)) {
            if (i > 0 && !Character.isWhitespace(text.charAt(i - 1))) continue;
            String name = longestAt(text, i + 1, byName.keySet(), false);
            if (name == null) continue;
            String handle = longestAt(text, i + 1, byHandle.keySet(), true);
            boolean tagged = handle != null && handle.length() >= name.length();
            List<User> same = (tagged ? byHandle.get(handle) : byName.get(name)).stream()
                    .filter(u -> !u.getId().equals(senderId)).toList();
            if (same.size() > 1) {
                same = same.stream().filter(u -> pickedIds.contains(u.getPublicId())).toList();
            }
            if (same.size() == 1) result.add(same.get(0).getId());
            i += (tagged ? handle : name).length();
        }
        return result;
    }

    /** text의 from 자리에서 시작하는 가장 긴 이름. endsWithNumber면 바로 뒤에 숫자가 이어지는 것은 뺀다 (#0427과 #04271) */
    private static String longestAt(String text, int from, Set<String> names, boolean endsWithNumber) {
        String best = null;
        for (String n : names) {
            if (!text.startsWith(n, from) || (best != null && best.length() >= n.length())) continue;
            int end = from + n.length();
            if (endsWithNumber && end < text.length() && text.charAt(end) >= '0' && text.charAt(end) <= '9') continue;
            best = n;
        }
        return best;
    }

    /** 멘션을 다시 계산해 저장하고, 불린 사람들의 공개 UUID를 돌려준다 */
    private List<String> saveMentions(ChatMessage m, Collection<String> picked) {
        mentionRepository.deleteAllByMessageId(m.getId());
        Set<Long> ids = resolveMentions(m.getGatheringId(), m.getUserId(), m.getContent(), picked);
        ids.forEach(id -> mentionRepository.save(new ChatMessageMention(m.getId(), id)));
        return userRepository.findAllById(ids).stream().map(User::getPublicId).toList();
    }

    /** 조회한 메시지들에 "불린 사람" 목록을 한 번의 조회로 채운다 */
    private List<ChatMessageView> withMentions(List<ChatMessageView> views) {
        if (views.isEmpty()) return views;
        Map<Long, List<String>> byMessage = new HashMap<>();
        for (Object[] row : mentionRepository.findPublicIdsByMessageIds(views.stream().map(ChatMessageView::id).toList())) {
            byMessage.computeIfAbsent((Long) row[0], k -> new ArrayList<>()).add((String) row[1]);
        }
        return views.stream().map(v -> v.withMentions(byMessage.getOrDefault(v.id(), List.of()))).toList();
    }

    /**
     * 내가 보낸 메시지 고치기. 고치기 전 내용은 수정 기록으로 남아 참여자 누구나 "수정됨"을 눌러 볼 수 있다.
     * @throws NotParticipantException  참여자가 아님
     * @throws IllegalArgumentException 남의 메시지·지운 메시지·없는 메시지, 빈 내용·너무 긴 내용·지금과 같은 내용
     */
    @Transactional
    public ChatMessageView edit(Long gatheringId, Long userId, Long messageId, String content) {
        return edit(gatheringId, userId, messageId, content, List.of());
    }

    /** 내가 보낸 메시지 고치기 (멘션도 고친 글 기준으로 다시 정한다). picked는 send와 같다 */
    @Transactional
    public ChatMessageView edit(Long gatheringId, Long userId, Long messageId, String content, Collection<String> picked) {
        checkCanChat(gatheringId, userId);
        ChatMessage m = ownMessage(gatheringId, userId, messageId, "고칠");
        if (m.isDeleted()) {
            throw new IllegalArgumentException("삭제된 메시지는 고칠 수 없어요.");
        }
        String text = checkText(content);
        if (text.equals(m.getContent())) {
            throw new IllegalArgumentException("바뀐 내용이 없어요.");
        }
        revisionRepository.save(m.edit(text));
        return view(m, saveMentions(m, picked));
    }

    /**
     * 메시지의 이전 내용들과 지금 내용 (오래된 순). 참여자면 누구나 볼 수 있다. 지운 메시지는 빈 목록.
     * @throws NotParticipantException  참여자가 아님
     * @throws IllegalArgumentException 이 방의 메시지가 아님
     */
    public List<ChatRevisionView> revisions(Long gatheringId, Long userId, Long messageId) {
        checkCanChat(gatheringId, userId);
        ChatMessage m = messageIn(gatheringId, messageId);
        if (blockRepository.existsById(new UserBlock.Key(userId, m.getUserId()))) {
            throw new IllegalArgumentException("메시지를 찾을 수 없어요.");
        }
        if (m.isDeleted()) return List.of();
        List<ChatRevisionView> result = new ArrayList<>();
        for (ChatMessageRevision r : revisionRepository.findByMessageIdOrderByIdAsc(m.getId())) {
            result.add(new ChatRevisionView(r.getContent(), r.getWrittenAt(), false));
        }
        result.add(new ChatRevisionView(m.getContent(), m.currentWrittenAt(), true));
        return result;
    }

    /**
     * 내가 보낸 메시지 지우기 (수정 기록도 함께). 이미 지운 메시지면 아무것도 하지 않고 성공으로 본다.
     * @return 지운 메시지 id
     * @throws NotParticipantException  참여자가 아님
     * @throws IllegalArgumentException 이 방의 메시지가 아니거나 내가 보낸 메시지가 아님
     */
    @Transactional
    public long delete(Long gatheringId, Long userId, Long messageId) {
        checkCanChat(gatheringId, userId);
        ChatMessage m = ownMessage(gatheringId, userId, messageId, "지울");
        m.delete();
        revisionRepository.deleteAllByMessageId(m.getId());   // 지운 메시지는 이전 내용도 남기지 않는다
        mentionRepository.deleteAllByMessageId(m.getId());
        gatheringRepository.unpinIf(gatheringId, m.getId());
        return m.getId();
    }

    /** 앞뒤 공백을 지우고 1~500자만 받는다 */
    private static String checkText(String content) {
        String text = content == null ? "" : content.strip();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("메시지를 입력해 주세요.");
        }
        if (text.length() > ChatMessage.MAX_LENGTH) {
            throw new IllegalArgumentException("메시지는 " + ChatMessage.MAX_LENGTH + "자까지 보낼 수 있어요.");
        }
        return text;
    }

    private ChatMessage messageIn(Long gatheringId, Long messageId) {
        ChatMessage m = messageId == null ? null : repository.findById(messageId).orElse(null);
        if (m == null || !m.getGatheringId().equals(gatheringId)) {
            throw new IllegalArgumentException("메시지를 찾을 수 없어요.");
        }
        return m;
    }

    private ChatMessage ownMessage(Long gatheringId, Long userId, Long messageId, String verb) {
        ChatMessage m = messageIn(gatheringId, messageId);
        if (!m.getUserId().equals(userId)) {
            throw new IllegalArgumentException("내가 보낸 메시지만 " + verb + " 수 있어요.");
        }
        return m;
    }

    private ChatMessageView view(ChatMessage m, List<String> mentions) {
        User u = userRepository.findById(m.getUserId()).orElse(null);
        return new ChatMessageView(m.getId(), u == null ? null : u.getPublicId(),
                u == null ? null : u.getNickname(), u == null ? null : u.getProfileImageUrl(),
                m.getContent(), m.getCreatedAt(), m.isDeleted(), m.isEdited(), mentions);
    }
}
