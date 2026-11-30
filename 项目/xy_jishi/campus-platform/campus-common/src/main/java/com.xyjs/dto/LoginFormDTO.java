package com.xyjs.dto;

import lombok.Data;

/**
 * 登录表单：手机号 + 验证码或密码。
 */
@Data
public class LoginFormDTO {
    private String phone;
    private String code;
    private String password;
}
