package com.example.nadeuri.report.web;

import com.example.nadeuri.global.security.LoginUser;
import com.example.nadeuri.report.service.SuspensionService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * 이용 정지된 회원은 바꾸는 요청(POST 등)을 할 수 없다. 로그아웃·탈퇴, 읽음 표시만 된다.
 * Spring Security 다음에 돌아서 로그인한 회원을 알 수 있다. 채팅 WebSocket은 ChatWebSocketHandler가 따로 막는다.
 */
@Component
@RequiredArgsConstructor
public class SuspensionFilter extends OncePerRequestFilter {

    private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");
    private static final Set<String> ALLOWED = Set.of("/logout", "/me/withdraw", "/login");

    private final SuspensionService suspension;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return READS.contains(request.getMethod()) || ALLOWED.contains(path)
                || path.startsWith("/api/notifications/") || (path.startsWith("/api/messages/") && path.endsWith("/read"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user) || !suspension.isSuspended(user.getId())) {
            chain.doFilter(request, response);
            return;
        }
        if (request.getRequestURI().startsWith(request.getContextPath() + "/api/")) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"message\":\"" + SuspensionService.MESSAGE + "\"}");
        } else {
            response.sendRedirect(request.getContextPath() + "/suspended");
        }
    }
}
