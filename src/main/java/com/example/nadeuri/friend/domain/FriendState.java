package com.example.nadeuri.friend.domain;

/** 나와 그 사람의 친구 상태 */
public enum FriendState {
    NONE,
    /** 내가 요청을 보냄 */
    SENT,
    /** 그 사람이 나에게 요청을 보냄 */
    RECEIVED,
    FRIENDS
}
