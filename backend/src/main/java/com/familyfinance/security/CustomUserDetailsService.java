package com.familyfinance.security;

import com.familyfinance.domain.entity.User;
import com.familyfinance.repository.UserRepo;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Locale;

/** 010 research R4: tìm theo tên đăng nhập hoặc email, không phân biệt hoa thường. */
@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepo userRepo;

    /** Tìm người dùng theo email (có ký tự @) hoặc tên đăng nhập, không phân biệt hoa thường. */
    @Override
    public UserDetails loadUserByUsername(String usernameOrEmail) throws UsernameNotFoundException {
        String key = usernameOrEmail == null ? "" : usernameOrEmail.trim().toLowerCase(Locale.ROOT);
        User user = (key.contains("@") ? userRepo.findByEmailLower(key) : userRepo.findByUsernameLower(key))
                .orElseThrow(() -> new UsernameNotFoundException("Không tìm thấy tài khoản"));
        return new CustomUserDetails(user, null);
    }
}
