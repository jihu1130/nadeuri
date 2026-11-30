package com.example.nadeuri.friend.controller;

import com.example.nadeuri.friend.domain.FriendState;
import com.example.nadeuri.friend.service.FriendService;
import com.example.nadeuri.global.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.UUID;

/** 친구 화면과 요청·수락·거절·끊기 (로그인). from=profile이면 그 회원의 프로필로 돌아간다 */
@Controller
@RequiredArgsConstructor
public class FriendController {

    private final FriendService service;

    @GetMapping("/friends")
    public String page(Model model, @AuthenticationPrincipal LoginUser user) {
        model.addAttribute("received", service.received(user.getId()));
        model.addAttribute("friends", service.friends(user.getId()));
        model.addAttribute("sent", service.sent(user.getId()));
        return "friends";
    }

    @PostMapping("/friends/add")
    public String add(@RequestParam String handle, RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        try {
            ra.addFlashAttribute("message", done(service.requestByHandle(user.getId(), handle)));
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("friendError", e.getMessage());
            ra.addFlashAttribute("handle", handle);
        }
        return "redirect:/friends";
    }

    @PostMapping("/users/{publicId}/friend")
    public String request(@PathVariable UUID publicId, RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        try {
            ra.addFlashAttribute("message", done(service.request(user.getId(), publicId)));
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("message", e.getMessage());
        }
        return "redirect:/users/" + publicId;
    }

    @PostMapping("/users/{publicId}/friend/accept")
    public String accept(@PathVariable UUID publicId, @RequestParam(required = false) String from,
                         RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        try {
            service.accept(user.getId(), publicId);
            ra.addFlashAttribute("message", "이제 친구예요!");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("message", e.getMessage());
        }
        return back(publicId, from);
    }

    @PostMapping("/users/{publicId}/friend/remove")
    public String remove(@PathVariable UUID publicId, @RequestParam(required = false) String from,
                         RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        service.remove(user.getId(), publicId);
        ra.addFlashAttribute("message", "정리했어요.");
        return back(publicId, from);
    }

    private static String done(FriendState s) {
        return s == FriendState.FRIENDS ? "이제 친구예요!" : "친구 요청을 보냈어요.";
    }

    private static String back(UUID publicId, String from) {
        return "profile".equals(from) ? "redirect:/users/" + publicId : "redirect:/friends";
    }
}
