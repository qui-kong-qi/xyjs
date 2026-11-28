package com.xyjs.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.util.RandomUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.xyjs.dto.LoginFormDTO;
import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.dto.UserPasswordUpdateDTO;
import com.xyjs.dto.UserProfileUpdateDTO;
import com.xyjs.dto.UserProfileVO;
import com.xyjs.entity.User;
import com.xyjs.entity.UserInfo;
import com.xyjs.mapper.UserMapper;
import com.xyjs.service.IUserInfoService;
import com.xyjs.service.IUserService;
import com.xyjs.utils.RedisConstants;
import com.xyjs.utils.RegexPatterns;
import com.xyjs.utils.RegexUtils;
import com.xyjs.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;
import org.springframework.util.StringUtils;

import javax.annotation.Resource;
import javax.servlet.http.HttpSession;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static com.xyjs.utils.RedisConstants.*;
import static com.xyjs.utils.SystemConstants.USER_NICK_NAME_PREFIX;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Slf4j
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private IUserInfoService userInfoService;

    @Override
    public Result sendCode(String phone, HttpSession session) {
        //判断手机号是否合法
        if (RegexUtils.isPhoneInvalid(phone)) {
            return Result.fail("手机号格式无效");
        }
        //生成验证码
        //RandomUtil.randomNumbers(6);生成6个随机数字
        String code = RandomUtil.randomNumbers(6);
        if (RegexUtils.isCodeInvalid(code)) {
            return Result.fail("验证码格式无效");
        }
        //存到Redis
        stringRedisTemplate.opsForValue().set(LOGIN_CODE_KEY + phone, code, LOGIN_CODE_TTL, TimeUnit.MINUTES);

        //发送验证码
        log.info("发送验证码：" + code + "给手机号：" + phone);
        //返回结果
        return Result.ok();
    }

    @Override
    public Result login(LoginFormDTO loginForm, HttpSession session) {
        // 检查手机号格式，避免使用无效账号发起登录。
        if (RegexUtils.isPhoneInvalid(loginForm.getPhone())) {
            return Result.fail("手机号格式无效");
        }

        // 根据手机号查询用户。
        User user = query().eq("phone", loginForm.getPhone()).one();

        // 有密码时优先走密码登录，否则使用短信验证码登录。
        if (StringUtils.hasText(loginForm.getPassword())) {
            if (user == null || !StringUtils.hasText(user.getPassword())) {
                return Result.fail("该账号尚未设置密码");
            }
            String encrypted = DigestUtils.md5DigestAsHex(loginForm.getPassword().getBytes());
            if (!encrypted.equals(user.getPassword())) {
                return Result.fail("密码错误");
            }
        } else {
            String cachedCode = stringRedisTemplate.opsForValue().get(LOGIN_CODE_KEY + loginForm.getPhone());
            if (cachedCode == null) {
                return Result.fail("验证码不存在");
            }
            if (!cachedCode.equals(loginForm.getCode())) {
                return Result.fail("验证码无效");
            }
        }

        // 首次验证码登录时自动创建用户。
        if (user == null) {
            user = new User();
            user.setPhone(loginForm.getPhone());
            user.setNickName(USER_NICK_NAME_PREFIX + RandomUtil.randomString(10));
            save(user);
        }

        return Result.ok(createLoginToken(user));
    }

    /**
     * 查询个人主页需要的基础资料和扩展资料。
     */
    @Override
    public UserProfileVO getProfile(Long userId) {
        User user = getById(userId);
        if (user == null) {
            return null;
        }
        UserInfo info = userInfoService.getById(userId);
        UserProfileVO profile = new UserProfileVO();
        profile.setId(user.getId());
        profile.setPhone(user.getPhone());
        profile.setNickName(user.getNickName());
        profile.setIcon(user.getIcon());
        profile.setHasPassword(StringUtils.hasText(user.getPassword()));
        if (info != null) {
            profile.setIntroduce(info.getIntroduce());
            profile.setCity(info.getCity());
            profile.setGender(info.getGender());
            profile.setBirthday(info.getBirthday());
            profile.setFans(info.getFans());
            profile.setFollowee(info.getFollowee());
        }
        return profile;
    }

    /**
     * 更新昵称、头像和个人介绍，并同步刷新 Redis 中的登录用户缓存。
     */
    @Override
    public Result updateProfile(UserProfileUpdateDTO request, String token) {
        User user = getById(UserHolder.getUser().getId());
        if (user == null) {
            return Result.fail("用户不存在");
        }
        if (StringUtils.hasText(request.getNickName())) {
            String nickname = request.getNickName().trim();
            if (nickname.length() > 20) {
                return Result.fail("昵称不能超过 20 个字符");
            }
            user.setNickName(nickname);
        }
        if (request.getIcon() != null) {
            user.setIcon(request.getIcon().trim());
        }
        updateById(user);

        UserInfo info = userInfoService.getById(user.getId());
        if (info == null) {
            info = new UserInfo().setUserId(user.getId());
        }
        if (request.getIntroduce() != null) {
            info.setIntroduce(request.getIntroduce().trim());
        }
        if (request.getCity() != null) {
            info.setCity(request.getCity().trim());
        }
        if (request.getGender() != null) {
            info.setGender(request.getGender());
        }
        if (request.getBirthday() != null) {
            info.setBirthday(request.getBirthday());
        }
        userInfoService.saveOrUpdate(info);
        refreshLoginCache(token, user);
        return Result.ok(getProfile(user.getId()));
    }

    /**
     * 设置或修改登录密码，已有密码时必须校验原密码。
     */
    @Override
    public Result changePassword(UserPasswordUpdateDTO request) {
        User user = getById(UserHolder.getUser().getId());
        if (user == null) {
            return Result.fail("用户不存在");
        }
        if (request.getNewPassword() == null || request.getNewPassword().length() < 6) {
            return Result.fail("新密码至少 6 位");
        }
        if (StringUtils.hasText(user.getPassword())) {
            if (!StringUtils.hasText(request.getOldPassword())) {
                return Result.fail("请输入原密码");
            }
            String oldEncrypted = DigestUtils.md5DigestAsHex(request.getOldPassword().getBytes());
            if (!oldEncrypted.equals(user.getPassword())) {
                return Result.fail("原密码错误");
            }
        }
        user.setPassword(DigestUtils.md5DigestAsHex(request.getNewPassword().getBytes()));
        updateById(user);
        return Result.ok();
    }

    /**
     * 创建登录 token，并把用户基础信息写入 Redis。
     */
    private String createLoginToken(User user) {
        String token = UUID.randomUUID().toString();
        UserDTO userDTO = new UserDTO();
        BeanUtils.copyProperties(user, userDTO);
        Map<String, Object> userMap = BeanUtil.beanToMap(userDTO, new HashMap<>(),
                CopyOptions
                        .create()
                        .setIgnoreNullValue(true)
                        .setFieldValueEditor((fieldName, fieldValue) -> fieldValue == null ? null : fieldValue.toString()));
        stringRedisTemplate.opsForHash().putAll(LOGIN_USER_KEY + token, userMap);
        stringRedisTemplate.expire(LOGIN_USER_KEY + token, LOGIN_USER_TTL, TimeUnit.MINUTES);
        return token;
    }

    /**
     * 资料修改后刷新当前 token 对应的 Redis 用户缓存。
     */
    private void refreshLoginCache(String token, User user) {
        if (!StringUtils.hasText(token)) {
            return;
        }
        Map<Object, Object> values = new HashMap<>();
        values.put("id", String.valueOf(user.getId()));
        values.put("nickName", user.getNickName());
        values.put("icon", user.getIcon() == null ? "" : user.getIcon());
        stringRedisTemplate.opsForHash().putAll(LOGIN_USER_KEY + token, values);
        stringRedisTemplate.expire(LOGIN_USER_KEY + token, LOGIN_USER_TTL, TimeUnit.MINUTES);
    }
}
