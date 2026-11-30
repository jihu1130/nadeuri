package com.example.nadeuri.user.controller;

import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.user.service.UserBlockService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.UUID;

/** 사용자 차단·해제 (로그인). 화면 폼(회원 프로필, 프로필 설정)과 채팅방 설정의 API */
@Controller
@RequiredArgsConstructor
public class UserBlockController {

    private final UserBlockService service;

    @PostMapping("/users/{publicId}/block")
    public String block(@PathVariable UUID publicId, RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        try {
            service.block(user.getId(), publicId);
            ra.addFlashAttribute("message", "차단했어요. 모든 채팅방에서 이 사람의 메시지가 보이지 않아요.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("message", e.getMessage());
        }
        return "redirect:/users/" + publicId;
    }

    /** from=settings면 프로필 설정의 차단 목록으로 돌아간다 */
    @PostMapping("/users/{publicId}/unblock")
    public String unblock(@PathVariable UUID publicId, @RequestParam(required = false) String from,
                          RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        service.unblock(user.getId(), publicId);
        ra.addFlashAttribute("message", "차단을 풀었어요.");
        return "settings".equals(from) ? "redirect:/me/profile#blocks" : "redirect:/users/" + publicId;
    }

    @PostMapping("/api/users/{publicId}/block")
    public ResponseEntity<Void> blockApi(@PathVariable UUID publicId, @AuthenticationPrincipal LoginUser user) {
        try {
            service.block(user.getId(), publicId);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/users/{publicId}/unblock")
    public ResponseEntity<Void> unblockApi(@PathVariable UUID publicId, @AuthenticationPrincipal LoginUser user) {
        service.unblock(user.getId(), publicId);
        return ResponseEntity.noContent().build();
    }
}
