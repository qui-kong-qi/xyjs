package com.xyjs.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.xyjs.dto.LoginFormDTO;
import com.xyjs.dto.Result;
import com.xyjs.dto.UserPasswordUpdateDTO;
import com.xyjs.dto.UserProfileUpdateDTO;
import com.xyjs.dto.UserProfileVO;
import com.xyjs.entity.User;

import jakarta.servlet.http.HttpSession;

/**
 * <p>
 * 服务类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
public interface IUserService extends IService<User> {

    Result sendCode(String phone, HttpSession session);

    Result login(LoginFormDTO loginForm, HttpSession session);

    UserProfileVO getProfile(Long userId);

    Result updateProfile(UserProfileUpdateDTO request, String token);

    Result changePassword(UserPasswordUpdateDTO request);
}
