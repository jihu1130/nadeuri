-- 친구와 개인 채팅 (2026-11-30). 회원과 외래키로 묶지 않는다. 탈퇴하면 FriendService·DmService가 지운다.
-- 두 사람의 순서를 정해(작은 id = user_low) 한 쌍에 한 줄만 있게 한다.
ALTER TABLE users
    ADD COLUMN dm_policy VARCHAR(20) NOT NULL DEFAULT 'FRIENDS';   -- 개인 채팅 받기: ANYONE(누구나) / FRIENDS(친구만)

CREATE TABLE friendship (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    user_low     BIGINT      NOT NULL,
    user_high    BIGINT      NOT NULL,
    requester_id BIGINT      NOT NULL,   -- 먼저 요청한 사람
    accepted     BIT(1)      NOT NULL,   -- 0: 요청 중, 1: 친구
    created_at   DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_friendship_pair (user_low, user_high),
    KEY idx_friendship_high (user_high)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE dm_room (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    public_id       VARCHAR(36) NOT NULL,
    user_low        BIGINT      NOT NULL,
    user_high       BIGINT      NOT NULL,
    low_open        BIT(1)      NOT NULL,   -- 친구가 아니어도 이 방에서는 메시지를 받겠다 (먼저 보냈거나 거래 글 문의)
    high_open       BIT(1)      NOT NULL,
    low_read_id     BIGINT      NOT NULL,   -- 어디까지 읽었는지 (dm_message.id)
    high_read_id    BIGINT      NOT NULL,
    last_message_id BIGINT      NOT NULL,   -- 0: 아직 없음
    created_at      DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_dm_room_public (public_id),
    UNIQUE KEY uk_dm_room_pair (user_low, user_high),
    KEY idx_dm_room_high (user_high)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE dm_message (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    room_id    BIGINT       NOT NULL,
    sender_id  BIGINT       NOT NULL,
    content    VARCHAR(500) NOT NULL,   -- 지우면 빈 문자열
    created_at DATETIME(6)  NOT NULL,
    deleted_at DATETIME(6)  NULL,
    PRIMARY KEY (id),
    KEY idx_dm_message_room (room_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 알림창 소식이 모임이 아닌 곳(친구, 이야기 글)으로도 가게
ALTER TABLE notification
    ADD COLUMN link VARCHAR(200) NULL;
