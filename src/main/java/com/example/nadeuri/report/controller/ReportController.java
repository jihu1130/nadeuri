package com.example.nadeuri.report.controller;

import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.report.domain.Report;
import com.example.nadeuri.report.domain.ReportReason;
import com.example.nadeuri.report.domain.ReportTarget;
import com.example.nadeuri.report.service.ReportService;
import com.example.nadeuri.report.service.SuspensionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** 신고하기 (로그인), 이용 정지 안내 */
@Controller
@RequiredArgsConstructor
public class ReportController {

    private final ReportService service;
    private final SuspensionService suspension;

    @GetMapping("/reports/new")
    public String form(@RequestParam ReportTarget type, @RequestParam String id, Model model, @AuthenticationPrincipal LoginUser user) {
        try {
            return page(model, user, type, id, null);
        } catch (IllegalArgumentException e) {
            return done(model, e.getMessage());
        }
    }

    @PostMapping("/reports")
    public String report(@RequestParam ReportTarget type, @RequestParam String id, @RequestParam(required = false) ReportReason reason,
                         @RequestParam(required = false) String detail, Model model, @AuthenticationPrincipal LoginUser user) {
        if (reason == null) {
            model.addAttribute("error", "신고 이유를 골라 주세요.");
            return page(model, user, type, id, detail);
        }
        try {
            service.report(user.getId(), type, id, reason, detail);
        } catch (IllegalArgumentException e) {
            return done(model, e.getMessage());
        }
        return done(model, "신고를 받았어요. 확인한 뒤 알림으로 알려 드릴게요. 상대에게는 누가 신고했는지 알리지 않아요.");
    }

    @GetMapping("/suspended")
    public String suspended(Model model, @AuthenticationPrincipal LoginUser user) {
        model.addAttribute("until", suspension.until(user.getId()));
        return "report/suspended";
    }

    private String page(Model model, LoginUser user, ReportTarget type, String id, String detail) {
        model.addAttribute("subject", service.subject(user.getId(), type, id));
        model.addAttribute("id", id);
        model.addAttribute("reasons", ReportReason.values());
        model.addAttribute("detail", detail);
        model.addAttribute("detailMax", Report.DETAIL_MAX);
        return "report/form";
    }

    private static String done(Model model, String text) {
        model.addAttribute("text", text);
        return "report/done";
    }
}
