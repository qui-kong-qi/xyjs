package com.xyjs.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 修改登录密码请求。
 */
@Data
public class UserPasswordUpdateDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String oldPassword;
    private String newPassword;
}
