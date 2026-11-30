-- 채팅방 설정 (2026-11-30)
-- 방마다 알림: ALL(전체) / MENTIONS(나를 부를 때만) / OFF(끄기). 참여 기록에 두어 참여 취소 때 함께 지워진다.
ALTER TABLE participant
    ADD COLUMN chat_notify VARCHAR(20) NOT NULL DEFAULT 'ALL';

-- 사용자 차단: user_id가 blocked_user_id의 채팅을 보지 않는다 (상대에게는 알리지 않음).
-- 탈퇴하면 UserBlockService가 양쪽 기록을 지운다.
CREATE TABLE user_block (
    user_id         BIGINT      NOT NULL,   -- 차단한 사람 users.id
    blocked_user_id BIGINT      NOT NULL,   -- 차단당한 사람 users.id
    created_at      DATETIME(6) NOT NULL,   -- 한국 시간(KST)
    PRIMARY KEY (user_id, blocked_user_id),
    KEY idx_user_block_blocked (blocked_user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
