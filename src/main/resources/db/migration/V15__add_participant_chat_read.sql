-- 채팅을 어디까지 읽었는지 (2026-11-30). 이 번호보다 큰 남의 메시지가 "안 읽은 메시지"다.
-- 참여 기록에 두어서 참여 취소·모임 삭제·탈퇴 때 함께 지워진다.
ALTER TABLE participant
    ADD COLUMN chat_read_id BIGINT NOT NULL DEFAULT 0;   -- chat_message.id, 0 = 아직 없음

-- 이미 있던 대화는 모두 읽은 것으로 시작한다 (한꺼번에 안 읽음으로 뜨지 않게)
UPDATE participant p
SET p.chat_read_id = COALESCE((SELECT MAX(m.id) FROM chat_message m WHERE m.gathering_id = p.gathering_id), 0);
