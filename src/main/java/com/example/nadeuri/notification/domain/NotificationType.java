package com.example.nadeuri.notification.domain;

/** 알림창 소식 종류 */
public enum NotificationType {
    /** 내 모임에 누가 참여함 (모임장에게) */
    JOINED("🙋"),
    /** 내 모임에서 누가 참여를 취소함 (모임장에게) */
    LEFT("👋"),
    /** 모임 시간·장소가 바뀜 (참여자에게) */
    UPDATED("🗓️"),
    /** 모임장을 넘겨받음 (새 모임장에게) */
    HOST_TRANSFERRED("👑"),
    /** 내가 연 모임에 새 후기 (모임장에게) */
    REVIEWED("⭐"),
    /** 참여한 모임이 끝나기 전에 없어짐 (참여자에게) */
    DELETED("🚫"),
    /** 친구 요청을 받음 */
    FRIEND_REQUESTED("💌"),
    /** 내 친구 요청을 받아 줌 */
    FRIEND_ACCEPTED("🤝"),
    /** 이야기 글에 함께한 사람으로 태그됨 */
    TAGGED("🏷️"),
    /** 내 이야기 글에 댓글 */
    COMMENTED("💬");

    private final String emoji;

    NotificationType(String emoji) {
        this.emoji = emoji;
    }

    public String getEmoji() {
        return emoji;
    }
}
