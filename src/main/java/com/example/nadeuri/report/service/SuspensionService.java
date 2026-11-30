package com.example.nadeuri.report.service;

import com.example.nadeuri.global.util.Times;
import com.example.nadeuri.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** 이용 정지: 정해진 때까지 읽기만 할 수 있다 (SuspensionFilter, ChatWebSocketHandler가 막는다) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SuspensionService {

    public static final String MESSAGE = "이용이 정지되어 지금은 읽기만 할 수 있어요.";

    private final UserRepository users;

    /** 정지가 끝나는 때. 정지가 아니면 null */
    public LocalDateTime until(Long userId) {
        LocalDateTime t = userId == null ? null : users.findSuspendedUntil(userId).orElse(null);
        return t != null && t.isAfter(Times.now()) ? t : null;
    }

    public boolean isSuspended(Long userId) {
        return until(userId) != null;
    }
}
