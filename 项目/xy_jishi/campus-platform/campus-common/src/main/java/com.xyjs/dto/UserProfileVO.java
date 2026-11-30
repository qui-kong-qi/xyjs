package com.xyjs.dto;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/**
 * 用户资料视图：含手机号、粉丝/关注数等完整信息。
 */
@Data
public class UserProfileVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private String phone;
    private String nickName;
    private String icon;
    private String introduce;
    private String city;
    private Boolean gender;
    private LocalDate birthday;
    private Integer fans;
    private Integer followee;
    private Boolean hasPassword;
    private Boolean followed;
    private Boolean mutualFollow;
    private List<UserDTO> commonFollows;
}
