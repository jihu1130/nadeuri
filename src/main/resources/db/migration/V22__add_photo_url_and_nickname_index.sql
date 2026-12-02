-- 이야기 사진 주소로 글을 찾아 공개 범위를 확인한다 (PostPhotoController)
CREATE INDEX idx_post_photo_url ON post_photo (url);
-- "닉네임#번호" 친구 요청, @멘션에서 닉네임으로 찾는다
CREATE INDEX idx_users_nickname ON users (nickname);
