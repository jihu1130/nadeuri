package com.example.nadeuri.dm.controller;

import com.example.nadeuri.dm.domain.DmRoom;
import com.example.nadeuri.dm.service.DmService;
import com.example.nadeuri.global.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.UUID;

/** 개인 채팅 목록과 채팅 화면 (로그인) */
@Controller
@RequiredArgsConstructor
public class DmPageController {

    private final DmService service;

    @GetMapping("/messages")
    public String list(Model model, @AuthenticationPrincipal LoginUser user) {
        model.addAttribute("rooms", service.list(user.getId()));
        return "dm/list";
    }

    @GetMapping("/messages/{roomId}")
    public String room(@PathVariable UUID roomId, Model model, @AuthenticationPrincipal LoginUser user) {
        DmRoom r = service.room(user.getId(), roomId);
        model.addAttribute("room", r);
        model.addAttribute("other", service.otherUser(r, user.getId()));
        model.addAttribute("me", service.publicIdOf(user.getId()));
        model.addAttribute("canSend", service.canSend(user.getId(), r.other(user.getId())));
        model.addAttribute("unavailable", DmService.UNAVAILABLE);
        return "dm/room";
    }

    /** 회원 프로필·친구 목록의 "메시지" */
    @PostMapping("/users/{publicId}/message")
    public String open(@PathVariable UUID publicId, RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        try {
            return "redirect:/messages/" + service.openWith(user.getId(), publicId).getPublicId();
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("message", e.getMessage());
            return "redirect:/users/" + publicId;
        }
    }
}
