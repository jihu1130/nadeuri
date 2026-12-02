package com.example.nadeuri.user.service;

import com.example.nadeuri.chat.repository.ChatMessageMentionRepository;
import com.example.nadeuri.gathering.service.GatheringService;
import com.example.nadeuri.dm.service.DmService;
import com.example.nadeuri.friend.service.FriendService;
import com.example.nadeuri.notification.service.NotificationService;
import com.example.nadeuri.post.service.PostService;
import com.example.nadeuri.report.service.ReportService;
import com.example.nadeuri.user.domain.DmPolicy;
import com.example.nadeuri.review.service.ReviewService;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.domain.Visibility;
import com.example.nadeuri.user.dto.SocialProfile;
import com.example.nadeuri.user.dto.PasswordChangeRequest;
import com.example.nadeuri.user.dto.ProfileUpdateRequest;
import com.example.nadeuri.user.dto.SignUpRequest;
import com.example.nadeuri.user.exception.DuplicateUsernameException;
import com.example.nadeuri.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final GatheringService gatheringService;
    private final ProfileImageStorage profileImageStorage;
    private final RememberMeTokenStore rememberMeTokens;
    private final ReviewService reviewService;
    private final NotificationService notificationService;
    private final UserBlockService userBlockService;
    private final FriendService friendService;
    private final DmService dmService;
    private final PostService postService;
    private final ReportService reportService;
    private final ChatMessageMentionRepository mentions;

    /** 소셜 로그인(카카오, 구글) 성공 시: 처음이면 가입, 이미 있으면 프로필만 갱신 */
    @Transactional
    public User loginWithSocial(SocialProfile profile) {
        return repository.findByProviderAndProviderId(profile.provider(), profile.providerId())
                .map(u -> {
                    u.updateProfile(profile.nickname(), profile.profileImageUrl());
                    return u;
                })
                .orElseGet(() -> repository.save(new User(
                        profile.provider(), profile.providerId(), profile.nickname(), profile.profileImageUrl())));
    }

    /**
     * 우리 사이트(아이디 + 비밀번호) 회원가입. 비밀번호는 BCrypt로 해시해서 저장한다.
     * 같은 아이디로 동시에 가입하면 (provider, provider_id) 유니크 제약이 막는다.
     *
     * @throws DuplicateUsernameException 이미 사용 중인 아이디
     */
    @Transactional
    public User signUp(SignUpRequest req) {
        String username = SignUpRequest.normalizeUsername(req.username());
        if (repository.findByProviderAndProviderId(User.PROVIDER_LOCAL, username).isPresent()) {
            throw new DuplicateUsernameException();
        }
        try {
            return repository.saveAndFlush(
                    User.local(username, passwordEncoder.encode(req.password()), req.nickname().strip()));
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateUsernameException();
        }
    }

    public User get(Long userId) {
        return repository.findById(userId).orElseThrow(() -> new IllegalStateException("이미 탈퇴한 회원이에요."));
    }

    /**
     * 회원 탈퇴. 만든 모임은 지우고, 참여한 모임에서는 빠진 뒤 회원 정보를 지운다.
     * 아이디 회원은 비밀번호를 한 번 더 확인한다 (카카오 회원은 비밀번호가 없음).
     *
     * @throws IllegalArgumentException 비밀번호가 맞지 않음
     */
    @Transactional
    public void withdraw(Long userId, String password) {
        User user = get(userId);
        if (user.isLocal() && (password == null || !passwordEncoder.matches(password, user.getPassword()))) {
            throw new IllegalArgumentException("비밀번호가 맞지 않아요.");
        }
        gatheringService.removeAllFor(userId);
        reviewService.removeAllFor(userId);   // 남의 모임에 쓴 후기, 보내고 받은 "또 만나요"
        notificationService.removeAllFor(userId);
        mentions.deleteAllByUserId(userId);   // 이 회원을 부른 멘션 기록
        userBlockService.removeAllFor(userId);
        reportService.forget(userId);
        postService.removeAllFor(userId);
        friendService.removeAllFor(userId);
        dmService.removeAllFor(userId);   // 개인 채팅은 상대 쪽에서도 사라진다
        rememberMeTokens.removeAll(userId);
        repository.delete(user);
        profileImageStorage.deleteIfOwned(user.getProfileImageUrl());
    }

    /** 프로필 설정: 개인 채팅을 누구에게서 받을지 */
    @Transactional
    public void changeDmPolicy(Long userId, DmPolicy policy) {
        get(userId).changeDmPolicy(policy);
    }

    /** 프로필 설정: 활동 기록 공개 범위 (연 모임, 참여한 모임) */
    @Transactional
    public void changeVisibility(Long userId, Visibility hosted, Visibility joined) {
        get(userId).changeVisibility(hosted, joined);
    }

    /** 프로필 설정: 닉네임·자기소개 (앞뒤 공백은 지운다) */
    @Transactional
    public User updateProfile(Long userId, ProfileUpdateRequest req) {
        User user = get(userId);
        user.changeProfile(req.nickname().strip(), req.bio() == null ? null : req.bio().strip());
        return user;
    }

    /**
     * 프로필 사진 바꾸기. 새 사진을 먼저 저장하고, 예전에 올린 사진 파일은 지운다.
     * @throws IllegalArgumentException 그림이 아니거나 너무 큰 파일
     */
    @Transactional
    public User changePhoto(Long userId, MultipartFile file) {
        User user = get(userId);
        String old = user.getProfileImageUrl();
        user.changePhoto(profileImageStorage.store(file));
        profileImageStorage.deleteIfOwned(old);
        return user;
    }

    /** 프로필 사진 지우기 → 첫 글자 동그라미로 보인다 (카카오·구글 사진으로 다시 바뀌지 않음) */
    @Transactional
    public User removePhoto(Long userId) {
        User user = get(userId);
        String old = user.getProfileImageUrl();
        user.changePhoto(null);
        profileImageStorage.deleteIfOwned(old);
        return user;
    }

    /**
     * 비밀번호 바꾸기 (아이디 회원만). 모든 기기의 "로그인 상태 유지"도 함께 끊긴다.
     * @throws IllegalArgumentException 지금 비밀번호가 틀림, 새 비밀번호 두 칸이 다름, 지금과 같은 비밀번호
     * @throws IllegalStateException    카카오·구글 회원
     */
    @Transactional
    public void changePassword(Long userId, PasswordChangeRequest req) {
        User user = get(userId);
        if (!user.isLocal()) {
            throw new IllegalStateException("카카오·구글 회원은 비밀번호가 없어요.");
        }
        if (!passwordEncoder.matches(req.currentPassword(), user.getPassword())) {
            throw new IllegalArgumentException("지금 비밀번호가 맞지 않아요.");
        }
        if (!req.passwordsMatch()) {
            throw new IllegalArgumentException("새 비밀번호 두 칸이 서로 달라요.");
        }
        if (req.currentPassword().equals(req.newPassword())) {
            throw new IllegalArgumentException("지금과 다른 비밀번호로 정해 주세요.");
        }
        user.changePassword(passwordEncoder.encode(req.newPassword()));
        // 다른 기기에 남은 "로그인 상태 유지"도 끊는다 (비밀번호를 바꾸는 흔한 이유가 계정 도용 걱정이라서)
        rememberMeTokens.removeAll(userId);
    }

    @Transactional
    public void markLoggedIn(Long userId) {
        repository.findById(userId).ifPresent(User::markLoggedIn);
    }
}
