-- 채팅 @멘션으로 부른 사람 (메시지마다 여러 명).
-- 글에는 "@닉네임"만 남으므로, 닉네임이 같은 사람이 있어도 실제로 부른 사람만 여기에 적는다.
-- 메시지를 고치면 다시 계산하고, 메시지·모임을 지우면 함께 지운다 (ChatService, GatheringService).
CREATE TABLE chat_message_mention (
    message_id BIGINT NOT NULL,   -- chat_message.id
    user_id    BIGINT NOT NULL,   -- 불린 사람 users.id
    PRIMARY KEY (message_id, user_id),
    KEY idx_chat_message_mention_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
