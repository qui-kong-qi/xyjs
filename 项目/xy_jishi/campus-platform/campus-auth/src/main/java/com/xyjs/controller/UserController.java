package com.xyjs.controller;



import com.xyjs.dto.*;
import com.xyjs.entity.User;
import com.xyjs.entity.UserInfo;
import com.xyjs.service.IUserInfoService;
import com.xyjs.service.IUserService;

import com.xyjs.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * <p>
 * 前端控制器
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Slf4j
@RestController
@RequestMapping("/user")
public class UserController {

    @Resource
    private IUserService userService;

    @Resource
    private IUserInfoService userInfoService;

    /**
     * 发送手机验证码
     */
    @PostMapping("code")
    public Result sendCode(@RequestParam("phone") String phone, HttpSession session) {
        return userService.sendCode(phone,session);
    }

    /**
     * 登录功能
     * @param loginForm 登录参数，包含手机号、验证码；或者手机号、密码
     */
    @PostMapping("/login")
    public Result login(@RequestBody LoginFormDTO loginForm, HttpSession session){
        return userService.login(loginForm, session);
    }



    /** 查询当前登录用户资料 */
    @GetMapping("/me")
    public Result<UserProfileVO> me(){
        UserDTO userDTO = UserHolder.getUser();
        return Result.ok(userService.getProfile(userDTO.getId()));
    }
    @GetMapping("/internal/profile/{id:\\d+}")
    public Result<UserProfileVO> getProfileInternal(@PathVariable("id") Long id){
        UserProfileVO profile = userService.getProfile(id);
        if (profile == null) {
            return Result.fail("用户不存在");
        }
        return Result.ok(profile);
    }

    /**
     * 修改当前用户昵称、头像和个人介绍。
     */
    @PutMapping("/profile")
    public Result updateProfile(@RequestBody UserProfileUpdateDTO request, HttpServletRequest httpRequest) {
        return userService.updateProfile(request, httpRequest.getHeader("authorization"));
    }

    /**
     * 设置或修改当前用户的登录密码。
     */
    @PutMapping("/password")
    public Result updatePassword(@RequestBody UserPasswordUpdateDTO request) {
        return userService.changePassword(request);
    }

    /** 查询指定用户的入驻详情 */
    @GetMapping("/info/{id}")
    public Result info(@PathVariable("id") Long userId){
        // 查询详情
        UserInfo info = userInfoService.getById(userId);
        if (info == null) {
            // 没有详情，应该是第一次查看详情
            return Result.ok();
        }
        info.setCreateTime(null);
        info.setUpdateTime(null);
        // 返回
        return Result.ok(info);
    }
    /** 查询指定用户昵称、头像 */
    @GetMapping("/{id:\\d+}")
    public Result getUser(@PathVariable("id") Long id){
        // 查询用户
        User user = userService.getById(id);
        if (user == null) {
            return Result.fail("用户不存在");
        }
        // 返回用户
        return Result.ok(toUserDTO(user));
    }

    /**
     * 内部接口：供其他微服务按 ID 查询用户昵称、头像。
     * 该路径已在 Mvconfig 中排除登录拦截，服务间调用无需携带 token。
     */
    @GetMapping("/internal/{id:\\d+}")
    public Result getUserInternal(@PathVariable("id") Long id){
        User user = userService.getById(id);
        if (user == null) {
            return Result.fail("用户不存在");
        }
        return Result.ok(toUserDTO(user));
    }

    /** 只对外暴露昵称、头像等公开字段，避免手机号、密码外泄 */
    private UserDTO toUserDTO(User user) {
        UserDTO userDTO = new UserDTO();
        userDTO.setId(user.getId());
        userDTO.setNickName(user.getNickName());
        userDTO.setIcon(user.getIcon());
        return userDTO;
    }
    /**
     * 保存或更新用户信息
     */
    @PostMapping("/info/internal/saveOrUpdate")
    public Result saveOrUpdate(@RequestBody UserInfo userInfo) {
        return Result.ok(userInfoService.saveOrUpdate(userInfo));
    }

}
