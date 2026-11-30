package com.example.nadeuri.notification.dto;

/** 회원의 알림창 소식이 바뀜 (저장이 끝난 뒤 열린 화면에 보낸다). newId는 새로 생긴 소식, 읽음·지우기면 null */
public record NotificationChanged(Long userId, Long newId) {
}
