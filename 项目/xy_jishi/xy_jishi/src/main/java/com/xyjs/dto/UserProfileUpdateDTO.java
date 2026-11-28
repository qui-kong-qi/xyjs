package com.xyjs.dto;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * 修改个人资料请求：昵称、头像、简介等。
 */
@Data
public class UserProfileUpdateDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String nickName;
    private String icon;
    private String introduce;
    private String city;
    private Boolean gender;
    private LocalDate birthday;
}
