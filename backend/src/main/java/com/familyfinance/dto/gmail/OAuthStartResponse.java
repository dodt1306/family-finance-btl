package com.familyfinance.dto.gmail;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Địa chỉ trang đồng ý của Google. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OAuthStartResponse {
    private String authUrl;
}
