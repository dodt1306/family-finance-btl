package com.familyfinance.mapper;

import com.familyfinance.domain.entity.User;
import com.familyfinance.dto.LoginResponse;
import com.familyfinance.dto.UserResponse;
import com.familyfinance.service.auth.SessionService;
import org.mapstruct.AfterMapping;
import org.mapstruct.Builder;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

/**
 * 010 (Nguyên tắc IV): DTO người dùng / đăng nhập dựng từ entity User.
 * Tắt builder: DTO có @Builder của Lombok, MapStruct sẽ dùng builder và bỏ qua @AfterMapping trên đích.
 */
@Mapper(componentModel = "spring", builder = @Builder(disableBuilder = true))
public interface AuthMapper {

    /** Thông tin người dùng cho /api/auth/me. */
    @Mapping(target = "familyId", source = "family.id")
    @Mapping(target = "familyName", source = "family.name")
    @Mapping(target = "displayName", expression = "java(user.effectiveName())")
    @Mapping(target = "needsEmail", expression = "java(user.getEmail() == null || user.getEmail().isBlank())")
    @Mapping(target = "hasFamily", expression = "java(user.getFamily() != null)")
    @Mapping(target = "role", expression = "java(user.getFamily() == null ? null : user.getRole())")
    UserResponse toMe(User user);

    /** Kết quả đăng nhập: người dùng và phiên vừa cấp. */
    @Mapping(target = "familyId", source = "family.id")
    @Mapping(target = "familyName", source = "family.name")
    @Mapping(target = "role", expression = "java(user.getFamily() == null ? null : user.getRole())")
    @Mapping(target = "displayName", expression = "java(user.effectiveName())")
    @Mapping(target = "tokenType", constant = "Bearer")
    @Mapping(target = "token", ignore = true)
    @Mapping(target = "expiresIn", ignore = true)
    @Mapping(target = "user", ignore = true)
    LoginResponse toLogin(User user, @Context SessionService.Issued issued);

    /** Gán token, thời hạn của phiên vào kết quả đăng nhập. */
    @AfterMapping
    default void fillLogin(User user, @MappingTarget LoginResponse dto, @Context SessionService.Issued issued) {
        dto.setToken(issued.token());
        dto.setExpiresIn(issued.expiresInSeconds());
        dto.setUser(toMe(user));
    }
}
