package com.example.nadeuri.dm.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 없는 개인 채팅방이거나 내 방이 아님. 남의 방이 있는지 알 수 없게 둘 다 404 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class DmRoomNotFoundException extends RuntimeException {
    public DmRoomNotFoundException() {
        super("개인 채팅방을 찾을 수 없습니다.");
    }
}
