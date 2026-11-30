package com.example.nadeuri.dm.controller;

import com.example.nadeuri.chat.service.ChatSendLimiter;
import com.example.nadeuri.dm.dto.DmMessageView;
import com.example.nadeuri.dm.service.DmService;
import com.example.nadeuri.global.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 개인 채팅 API. 내 방이 아니면(로그인 안 함 포함) 404.
 * 새 메시지는 알림 WebSocket(/ws/notifications)의 {"type":"dm"}으로 받는다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/messages/{roomId}")
public class DmApiController {

    private final DmService service;
    private final ChatSendLimiter limiter;

    @GetMapping
    public List<DmMessageView> messages(@PathVariable UUID roomId, @RequestParam(required = false) Long before,
                                        @RequestParam(required = false) Long after, @AuthenticationPrincipal LoginUser user) {
        Long me = user == null ? null : user.getId();
        return after != null ? service.since(me, roomId, after) : service.history(me, roomId, before);
    }

    /** 보낸 메시지, 보낼 수 없으면 400 {"message"}, 너무 빠르면 429 (모임 채팅과 함께 1초 5개) */
    @PostMapping
    public ResponseEntity<?> send(@PathVariable UUID roomId, @RequestParam String content, @AuthenticationPrincipal LoginUser user) {
        long wait = limiter.tryAcquire(user.getId());
        if (wait > 0) {
            return ResponseEntity.status(429).body(Map.of("message",
                    "너무 빨리 보내고 있어요. " + (wait + 999) / 1000 + "초 뒤에 다시 보낼 수 있어요."));
        }
        try {
            return ResponseEntity.ok(service.send(user.getId(), roomId, content));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/read")
    public ResponseEntity<Void> read(@PathVariable UUID roomId, @RequestParam long id, @AuthenticationPrincipal LoginUser user) {
        service.read(user.getId(), roomId, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{messageId}/delete")
    public ResponseEntity<?> delete(@PathVariable UUID roomId, @PathVariable Long messageId, @AuthenticationPrincipal LoginUser user) {
        try {
            service.delete(user.getId(), roomId, messageId);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
}
