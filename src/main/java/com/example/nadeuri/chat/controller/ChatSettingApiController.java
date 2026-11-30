package com.example.nadeuri.chat.controller;

import com.example.nadeuri.chat.dto.ChatMessageView;
import com.example.nadeuri.chat.service.ChatService;
import com.example.nadeuri.gathering.domain.ChatNotify;
import com.example.nadeuri.gathering.service.GatheringService;
import com.example.nadeuri.global.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** 고정한 메시지 읽기와 채팅방 설정: 이 방의 알림 (참여자만, 아니면 403). 글자 크기는 브라우저에만, 차단은 UserBlockController */
@RestController
@RequiredArgsConstructor
public class ChatSettingApiController {

    private final ChatService chatService;
    private final GatheringService gatheringService;

    /** 고정한 메시지 (없으면 204). 고정·해제는 채팅 WebSocket으로 한다 */
    @GetMapping("/api/gatherings/{id}/chat/pinned")
    public ResponseEntity<ChatMessageView> pinned(@PathVariable("id") UUID publicId, @AuthenticationPrincipal LoginUser user) {
        ChatMessageView m = chatService.pinned(gatheringService.idOf(publicId), user == null ? null : user.getId());
        return m == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(m);
    }

    @PostMapping("/api/gatherings/{id}/chat/notify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeNotify(@PathVariable("id") UUID publicId, @RequestParam ChatNotify level,
                             @AuthenticationPrincipal LoginUser user) {
        chatService.changeNotify(gatheringService.idOf(publicId), user.getId(), level);
    }
}
