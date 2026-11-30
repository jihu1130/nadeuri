package com.example.nadeuri.report.controller;

import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.global.util.Times;
import com.example.nadeuri.report.domain.ReportStatus;
import com.example.nadeuri.report.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.UUID;

/** 신고 관리 (관리자만, 아니면 404) */
@Controller
@RequiredArgsConstructor
@RequestMapping("/admin")
public class AdminReportController {

    private final ReportService service;

    @GetMapping("/reports")
    public String list(@RequestParam(defaultValue = "OPEN") ReportStatus status, @RequestParam(defaultValue = "0") int page,
                       Model model, @AuthenticationPrincipal LoginUser user) {
        int p = Math.max(0, page);
        var rows = service.rows(user.getId(), status, p);
        model.addAttribute("rows", rows);
        model.addAttribute("openCount", service.openCount(user.getId()));
        model.addAttribute("status", status);
        model.addAttribute("statuses", ReportStatus.values());
        model.addAttribute("days", ReportService.SUSPEND_DAYS);
        model.addAttribute("page", p);
        model.addAttribute("hasNext", rows.size() == ReportService.PAGE_SIZE);
        model.addAttribute("now", Times.now());
        return "report/admin";
    }

    @PostMapping("/reports/{id}/dismiss")
    public String dismiss(@PathVariable Long id, RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        return run(ra, "문제없음으로 처리했어요.", () -> service.dismiss(user.getId(), id));
    }

    @PostMapping("/reports/{id}/remove")
    public String remove(@PathVariable Long id, RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        return run(ra, "내용을 지웠어요.", () -> service.remove(user.getId(), id));
    }

    @PostMapping("/reports/{id}/suspend")
    public String suspend(@PathVariable Long id, @RequestParam int days,
                          @RequestParam(defaultValue = "false") boolean removeToo, RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        return run(ra, "이용을 정지했어요.", () -> service.suspend(user.getId(), id, days, removeToo));
    }

    @PostMapping("/users/{publicId}/lift")
    public String lift(@PathVariable UUID publicId, RedirectAttributes ra, @AuthenticationPrincipal LoginUser user) {
        return run(ra, "정지를 풀었어요.", () -> service.lift(user.getId(), publicId));
    }

    private static String run(RedirectAttributes ra, String done, Runnable task) {
        try {
            task.run();
            ra.addFlashAttribute("message", done);
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("message", e.getMessage());
        }
        return "redirect:/admin/reports";
    }
}
