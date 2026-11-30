package com.example.nadeuri.post.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 없는 글이거나 볼 수 없는 글. 비공개 글이 있는지 알 수 없게 둘 다 404 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class PostNotFoundException extends RuntimeException {
    public PostNotFoundException() {
        super("글을 찾을 수 없습니다.");
    }
}
