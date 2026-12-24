package com.familyfinance.security;

import com.familyfinance.domain.entity.User;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Người dùng đã xác thực. 010 research R3: có thể chưa thuộc gia đình (familyId, role = null).
 * Quyền: luôn ROLE_USER; có gia đình thì thêm FAMILY_MEMBER (mở API tài chính) và ROLE_ADMIN / ROLE_MEMBER.
 */
@Getter
public class CustomUserDetails implements UserDetails {

    public static final String FAMILY_MEMBER = "FAMILY_MEMBER";

    private final UUID id;
    private final String username;
    private final String displayName;
    private final String password;
    private final UUID familyId;
    private final String familyName;
    private final String role;
    /** Phiên đăng nhập của request hiện tại (null khi xác thực bằng mật khẩu). */
    private final UUID sessionId;
    private final Collection<? extends GrantedAuthority> authorities;

    /** Dựng thông tin đăng nhập từ người dùng và phiên hiện tại. */
    public CustomUserDetails(User user, UUID sessionId) {
        this.id = user.getId();
        this.username = user.getUsername();
        this.displayName = user.effectiveName();
        this.password = user.getPassword();
        this.familyId = user.getFamily() == null ? null : user.getFamily().getId();
        this.familyName = user.getFamily() == null ? null : user.getFamily().getName();
        this.role = familyId == null ? null : user.getRole();
        this.sessionId = sessionId;
        List<GrantedAuthority> list = new ArrayList<>();
        list.add(new SimpleGrantedAuthority("ROLE_USER"));
        if (familyId != null) {
            list.add(new SimpleGrantedAuthority(FAMILY_MEMBER));
            if (role != null) {
                list.add(new SimpleGrantedAuthority("ROLE_" + role));
            }
        }
        this.authorities = List.copyOf(list);
    }

    /** Người dùng đã thuộc gia đình nào chưa. */
    public boolean hasFamily() {
        return familyId != null;
    }

    /** Tài khoản không có thời hạn sử dụng. */
    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    /** Khóa tạm do nhập sai được xử lý ở AuthThrottleService, không ở đây. */
    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    /** Mật khẩu không có thời hạn. */
    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    /** Tài khoản luôn hoạt động. */
    @Override
    public boolean isEnabled() {
        return true;
    }
}
