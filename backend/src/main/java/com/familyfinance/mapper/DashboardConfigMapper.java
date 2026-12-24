package com.familyfinance.mapper;

import com.familyfinance.domain.entity.DashboardConfig;
import com.familyfinance.domain.entity.DashboardConfigRevision;
import com.familyfinance.dto.dashboard.DashboardConfigResponse;
import com.familyfinance.dto.dashboard.DashboardConfigVersionResponse;
import com.familyfinance.dto.dashboard.DashboardRevisionItem;
import com.familyfinance.dto.dashboard.UserRef;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring")
public interface DashboardConfigMapper {

    /** Cấu hình đầy đủ kèm người sửa cuối. */
    @Mapping(target = "version", source = "config.version")
    @Mapping(target = "content", source = "config.content")
    @Mapping(target = "updatedAt", source = "config.updatedAt")
    @Mapping(target = "updatedBy", source = "user")
    DashboardConfigResponse toResponse(DashboardConfig config, UserRef user);

    /** Chỉ phiên bản và người sửa cuối. */
    @Mapping(target = "version", source = "config.version")
    @Mapping(target = "updatedAt", source = "config.updatedAt")
    @Mapping(target = "updatedBy", source = "user")
    DashboardConfigVersionResponse toVersion(DashboardConfig config, UserRef user);

    /** Mục danh sách lịch sử (không kèm content). */
    @Mapping(target = "version", source = "rev.version")
    @Mapping(target = "createdAt", source = "rev.createdAt")
    @Mapping(target = "createdBy", source = "user")
    @Mapping(target = "content", ignore = true)
    DashboardRevisionItem toItem(DashboardConfigRevision rev, UserRef user);

    /** Chi tiết một phiên bản (kèm content). */
    @Mapping(target = "version", source = "rev.version")
    @Mapping(target = "createdAt", source = "rev.createdAt")
    @Mapping(target = "content", source = "rev.content")
    @Mapping(target = "createdBy", source = "user")
    DashboardRevisionItem toDetail(DashboardConfigRevision rev, UserRef user);
}
