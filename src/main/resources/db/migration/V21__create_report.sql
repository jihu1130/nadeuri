-- 신고와 이용 정지 (2026-11-30)
ALTER TABLE users
    ADD COLUMN suspended_until DATETIME(6) NULL;   -- 이때까지 읽기만 할 수 있다 (한국 시간). NULL이면 정지 아님

CREATE TABLE report (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    reporter_id    BIGINT        NULL,       -- 신고한 사람. 탈퇴하면 NULL
    target_type    VARCHAR(20)   NOT NULL,   -- ReportTarget
    target_id      BIGINT        NOT NULL,   -- 그 종류의 순번 id
    target_user_id BIGINT        NULL,       -- 신고된 글을 쓴 사람
    reason         VARCHAR(20)   NOT NULL,   -- ReportReason
    detail         VARCHAR(500)  NULL,       -- 신고한 사람의 설명
    snapshot       VARCHAR(1000) NOT NULL,   -- 신고할 때의 내용 (나중에 고치거나 지워도 확인할 수 있게)
    link           VARCHAR(200)  NULL,
    status         VARCHAR(20)   NOT NULL,   -- OPEN / RESOLVED / DISMISSED
    handled_by     BIGINT        NULL,       -- 처리한 관리자
    handled_at     DATETIME(6)   NULL,
    action         VARCHAR(100)  NULL,       -- 어떻게 처리했는지
    created_at     DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    KEY idx_report_status (status, id),
    KEY idx_report_target (target_type, target_id),
    KEY idx_report_reporter (reporter_id, id),
    KEY idx_report_target_user (target_user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
