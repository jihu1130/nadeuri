package com.example.nadeuri.notification.controller;

import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** 알림창 소식 읽음·지우기 (로그인, 내 소식만). 목록은 WebSocket(/ws/notifications)으로 받는다 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/notifications")
@ResponseStatus(HttpStatus.NO_CONTENT)
public class NotificationApiController {

    private final NotificationService service;

    @PostMapping("/{id}/read")
    public void read(@PathVariable Long id, @AuthenticationPrincipal LoginUser user) {
        service.read(user.getId(), id);
    }

    @PostMapping("/read-all")
    public void readAll(@RequestParam Long upTo, @AuthenticationPrincipal LoginUser user) {
        service.readAll(user.getId(), upTo);
    }

    @PostMapping("/{id}/delete")
    public void delete(@PathVariable Long id, @AuthenticationPrincipal LoginUser user) {
        service.delete(user.getId(), id);
    }

    @PostMapping("/delete-all")
    public void deleteAll(@RequestParam Long upTo, @AuthenticationPrincipal LoginUser user) {
        service.deleteAll(user.getId(), upTo);
    }
}
