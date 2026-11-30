-- 채팅방 위에 고정한 메시지 (2026-11-30). 방마다 하나, NULL이면 없음. 메시지를 지우면 함께 풀린다 (ChatService).
ALTER TABLE gathering
    ADD COLUMN pinned_message_id BIGINT NULL;   -- chat_message.id
