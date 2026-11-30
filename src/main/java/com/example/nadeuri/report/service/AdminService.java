package com.example.nadeuri.report.service;

import com.example.nadeuri.report.exception.ReportNotFoundException;
import com.example.nadeuri.user.domain.User;
import com.example.nadeuri.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 관리자 확인. 설정 nadeuri.admins에 적은 회원 공개 UUID(프로필 주소 /users/ 뒤의 값)만 관리자다.
 * 아이디가 아니라 UUID인 이유: 아직 없는 아이디를 적어 두면 남이 먼저 가입해 관리자가 될 수 있다.
 */
@Service
public class AdminService {

    private final Set<String> admins;
    private final UserRepository users;

    public AdminService(@Value("${nadeuri.admins:}") String admins, UserRepository users) {
        this.admins = Arrays.stream(admins.split(",")).map(String::strip).filter(s -> !s.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        this.users = users;
    }

    public boolean isAdmin(Long userId) {
        if (admins.isEmpty() || userId == null) return false;
        return users.findById(userId).map(User::getPublicId).filter(admins::contains).isPresent();
    }

    /** 관리자가 아니면 404 (관리자 화면이 있는지 알 수 없게) */
    public void require(Long userId) {
        if (!isAdmin(userId)) throw new ReportNotFoundException();
    }
}
