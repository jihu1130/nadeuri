package com.example.nadeuri.notification.dto;

import com.example.nadeuri.notification.domain.Notification;

import java.time.LocalDateTime;

/** 알림창 소식 한 줄. url이 null이면 갈 곳이 없는 소식 (없어진 모임) */
public record NotificationView(
        Long id,
        String emoji,
        String title,
        String text,
        String detail,
        String url,
        LocalDateTime at,
        boolean read
) {
    public static NotificationView of(Notification n, String gatheringPublicId, String currentTitle, String actorNickname) {
        String who = actorNickname == null ? "탈퇴한 회원" : actorNickname + "님";
        String text = switch (n.getType()) {
            case JOINED -> who + "이 참여했어요";
            case LEFT -> who + "이 참여를 취소했어요";
            case UPDATED -> "모임 정보가 바뀌었어요";
            case HOST_TRANSFERRED -> who + "이 모임장을 넘겼어요. 이제 내가 모임장이에요";
            case REVIEWED -> who + "이 후기를 남겼어요";
            case DELETED -> "모임장이 모임을 없앴어요";
            case TAGGED -> who + "이 이야기에 나를 태그했어요";
            case COMMENTED -> who + "이 댓글을 남겼어요";
            case REPORT_DONE -> "신고한 내용을 확인했어요";
            case CONTENT_REMOVED -> "운영 규칙에 따라 지워졌어요";
            case SUSPENDED -> "이용이 정지됐어요";
            case FRIEND_REQUESTED -> who + "이 친구 요청을 보냈어요";
            case FRIEND_ACCEPTED -> who + "이 친구 요청을 받아 줬어요";
        };
        String url = n.getLink() != null ? n.getLink() : gatheringPublicId == null ? null : "/gatherings/" + gatheringPublicId
                + (n.getType() == com.example.nadeuri.notification.domain.NotificationType.REVIEWED ? "#reviews" : "");
        return new NotificationView(n.getId(), n.getType().getEmoji(), currentTitle == null ? n.getTitle() : currentTitle,
                text, n.getDetail(), url, n.getCreatedAt(), n.getReadAt() != null);
    }
}
