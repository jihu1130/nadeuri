package com.example.nadeuri.post.controller;

import com.example.nadeuri.chat.service.ChatSendLimiter;
import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.post.domain.*;
import com.example.nadeuri.post.dto.PostDetail;
import com.example.nadeuri.post.dto.PostForm;
import com.example.nadeuri.post.service.PostService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.UUID;

/** 이야기(블로그) 화면. 목록과 글은 누구나(공개 범위는 PostService가 확인), 나머지는 로그인 */
@Controller
@RequiredArgsConstructor
@RequestMapping("/posts")
public class PostController {

    private final PostService service;
    private final ChatSendLimiter limiter;

    @GetMapping
    public String list(@RequestParam(required = false) PostCategory category, @RequestParam(required = false) UUID author,
                       @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
                       Model model, @AuthenticationPrincipal LoginUser user) {
        String word = q == null ? "" : q.strip();
        if (word.length() > 50) word = word.substring(0, 50);
        model.addAttribute("result", service.search(id(user), category, author, word, page));
        model.addAttribute("category", category);
        model.addAttribute("categories", PostCategory.values());
        model.addAttribute("author", author);
        model.addAttribute("q", word);
        return "post/list";
    }

    @GetMapping("/{publicId}")
    public String view(@PathVariable UUID publicId, Model model, @AuthenticationPrincipal LoginUser user) {
        PostDetail d = service.detail(id(user), publicId);
        model.addAttribute("d", d);
        model.addAttribute("statuses", TradeStatus.values());
        return "post/view";
    }

    @GetMapping("/new")
    public String form(@RequestParam(required = false) PostCategory category, @RequestParam(required = false) String gathering,
                       Model model, @AuthenticationPrincipal LoginUser user) {
        PostCategory c = category != null ? category : gathering != null ? PostCategory.REVIEW : PostCategory.PLACE;
        return page(model, user, PostForm.empty(c, gathering), null, List.of());
    }

    @PostMapping
    public String create(@Valid @ModelAttribute PostForm form, BindingResult binding,
                         @RequestParam(value = "photos", required = false) List<MultipartFile> files,
                         Model model, @AuthenticationPrincipal LoginUser user) {
        List<String> errors = errors(binding);
        if (errors.isEmpty()) {
            try {
                return "redirect:" + service.create(user.getId(), form, files).link();
            } catch (IllegalArgumentException e) {
                errors = List.of(e.getMessage());
            }
        }
        model.addAttribute("errors", errors);
        return page(model, user, form, null, List.of());
    }

    @GetMapping("/{publicId}/edit")
    public String editForm(@PathVariable UUID publicId, Model model, @AuthenticationPrincipal LoginUser user) {
        return page(model, user, service.editForm(user.getId(), publicId), publicId, service.photosOf(user.getId(), publicId));
    }

    @PostMapping("/{publicId}/edit")
    public String update(@PathVariable UUID publicId, @Valid @ModelAttribute PostForm form, BindingResult binding,
                         @RequestParam(value = "photos", required = false) List<MultipartFile> files,
                         Model model, @AuthenticationPrincipal LoginUser user) {
        List<String> errors = errors(binding);
        if (errors.isEmpty()) {
            try {
                return "redirect:" + service.update(user.getId(), publicId, form, files).link();
            } catch (IllegalArgumentException e) {
                errors = List.of(e.getMessage());
            }
        }
        model.addAttribute("errors", errors);
        return page(model, user, form, publicId, service.photosOf(user.getId(), publicId));
    }

    @PostMapping("/{publicId}/delete")
    public String delete(@PathVariable UUID publicId, RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        service.delete(user.getId(), publicId);
        ra.addFlashAttribute("message", "글을 지웠어요.");
        return "redirect:/posts";
    }

    @PostMapping("/{publicId}/status")
    public String status(@PathVariable UUID publicId, @RequestParam TradeStatus status, @AuthenticationPrincipal LoginUser user) {
        service.changeTradeStatus(user.getId(), publicId, status);
        return "redirect:/posts/" + publicId;
    }

    @PostMapping("/{publicId}/like")
    public String like(@PathVariable UUID publicId, @AuthenticationPrincipal LoginUser user) {
        service.toggleLike(user.getId(), publicId);
        return "redirect:/posts/" + publicId + "#like";
    }

    @PostMapping("/{publicId}/comments")
    public String comment(@PathVariable UUID publicId, @RequestParam String content, RedirectAttributes ra,
                          @AuthenticationPrincipal LoginUser user) {
        try {
            if (limiter.tryAcquire(user.getId()) > 0) throw new IllegalArgumentException("너무 빨리 쓰고 있어요. 잠시 뒤에 다시 해 주세요.");
            service.comment(user.getId(), publicId, content);
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("commentError", e.getMessage());
            ra.addFlashAttribute("commentText", content);
        }
        return "redirect:/posts/" + publicId + "#comments";
    }

    @PostMapping("/{publicId}/comments/{commentId}/delete")
    public String deleteComment(@PathVariable UUID publicId, @PathVariable Long commentId, @AuthenticationPrincipal LoginUser user) {
        service.deleteComment(user.getId(), publicId, commentId);
        return "redirect:/posts/" + publicId + "#comments";
    }

    @PostMapping("/{publicId}/untag")
    public String untag(@PathVariable UUID publicId, RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        service.untagMe(user.getId(), publicId);
        ra.addFlashAttribute("message", "태그에서 빠졌어요. 글쓴이가 다시 태그할 수 없어요.");
        return "redirect:/posts";
    }

    @PostMapping("/{publicId}/inquire")
    public String inquire(@PathVariable UUID publicId, RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        try {
            return "redirect:/messages/" + service.inquire(user.getId(), publicId).getPublicId();
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("message", e.getMessage());
            return "redirect:/posts/" + publicId;
        }
    }

    private String page(Model model, LoginUser user, PostForm form, UUID editId, List<PostPhoto> photos) {
        model.addAttribute("f", form);
        model.addAttribute("editId", editId);
        model.addAttribute("photos", photos);
        model.addAttribute("categories", PostCategory.values());
        model.addAttribute("visibilities", PostVisibility.values());
        model.addAttribute("statuses", TradeStatus.values());
        model.addAttribute("gatherings", service.gatheringChoices(user.getId()));
        model.addAttribute("me", service.publicIdOf(user.getId()));
        model.addAttribute("photoMax", Post.PHOTO_MAX);
        return "post/form";
    }

    private static List<String> errors(BindingResult binding) {
        return binding.getFieldErrors().stream()
                .map(e -> e.isBindingFailure() ? "입력한 값을 다시 확인해 주세요." : e.getDefaultMessage()).distinct().toList();
    }

    private static Long id(LoginUser user) {
        return user == null ? null : user.getId();
    }
}
