-- 알림창(상단 종)에 쌓이는 소식 (2026-11-30). 안 읽은 채팅은 여기 넣지 않고 participant.chat_read_id로 센다.
-- 모임·회원과 외래키로 묶지 않는다. 모임을 지우거나 탈퇴할 때 NotificationService가 함께 지운다.
CREATE TABLE notification (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    user_id       BIGINT       NOT NULL,   -- 받는 사람 users.id
    type          VARCHAR(30)  NOT NULL,   -- NotificationType
    gathering_id  BIGINT       NULL,       -- 없어진 모임이면 NULL
    title         VARCHAR(100) NOT NULL,   -- 그때의 모임 이름 (모임이 남아 있으면 지금 이름을 보여 준다)
    actor_user_id BIGINT       NULL,       -- 소식을 만든 사람 users.id
    detail        VARCHAR(300) NULL,       -- 바뀐 내용, 별점 등
    created_at    DATETIME(6)  NOT NULL,   -- 한국 시간(KST)
    read_at       DATETIME(6)  NULL,       -- NULL이면 안 읽음
    PRIMARY KEY (id),
    KEY idx_notification_user (user_id, id),
    KEY idx_notification_gathering (gathering_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
