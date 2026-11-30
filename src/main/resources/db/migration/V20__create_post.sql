-- 이야기(블로그): 장소 소개, 모임·장소 후기, 중고거래 (2026-11-30)
-- 모임·회원과 외래키로 묶지 않는다. 모임을 지우면 연결만 풀고(글은 남음), 탈퇴하면 PostService가 지운다.
CREATE TABLE post (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    public_id    VARCHAR(36)   NOT NULL,
    author_id    BIGINT        NOT NULL,
    category     VARCHAR(20)   NOT NULL,   -- PLACE / REVIEW / TRADE
    visibility   VARCHAR(20)   NOT NULL,   -- PUBLIC / FRIENDS / PRIVATE
    title        VARCHAR(100)  NOT NULL,
    content      VARCHAR(5000) NOT NULL,
    gathering_id BIGINT        NULL,       -- 다녀온 모임
    place_name   VARCHAR(100)  NULL,
    rating       INT           NULL,       -- 후기 별점 1~5
    price        INT           NULL,       -- 거래 가격(원), 0이면 나눔
    trade_status VARCHAR(20)   NULL,       -- SELLING / RESERVED / SOLD
    created_at   DATETIME(6)   NOT NULL,
    updated_at   DATETIME(6)   NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_post_public (public_id),
    KEY idx_post_author (author_id, id),
    KEY idx_post_category (category, id),
    KEY idx_post_gathering (gathering_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE post_photo (
    id       BIGINT       NOT NULL AUTO_INCREMENT,
    post_id  BIGINT       NOT NULL,
    position INT          NOT NULL,   -- 0부터
    url      VARCHAR(200) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_post_photo_post (post_id, position)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE post_like (
    post_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    PRIMARY KEY (post_id, user_id),
    KEY idx_post_like_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE post_comment (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    post_id    BIGINT       NOT NULL,
    user_id    BIGINT       NOT NULL,
    content    VARCHAR(500) NOT NULL,
    created_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    KEY idx_post_comment_post (post_id, id),
    KEY idx_post_comment_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 함께한 사람 태그. 태그된 사람이 스스로 빼면 removed = 1로 남겨, 글쓴이가 다시 태그하지 못하게 한다.
CREATE TABLE post_tag (
    post_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    removed BIT(1) NOT NULL,
    PRIMARY KEY (post_id, user_id),
    KEY idx_post_tag_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
