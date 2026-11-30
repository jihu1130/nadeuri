package com.example.nadeuri.chat.dto;

/**
 * 채팅방 참여자 한 명 (@멘션 자동완성·강조에 쓴다).
 * userId는 회원의 공개 UUID (DB 순번 id는 밖으로 내보내지 않는다).
 * tag는 닉네임이 같은 사람을 구분하는 숫자 4자리 (User.getTag).
 * blocked는 보는 사람이 차단한 사람인지.
 */
public record ChatMemberView(String userId, String nickname, String tag, String profileImageUrl, boolean blocked) {
}
