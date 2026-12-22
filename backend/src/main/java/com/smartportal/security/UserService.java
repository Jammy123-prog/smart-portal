package com.smartportal.security;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserMapper userMapper;
    private final JwtTokenProvider tokenProvider;
    private final PasswordEncoder encoder;
    private final LoginAttemptService attemptService;

    public AuthResponse login(LoginRequest req) {
        attemptService.check(req.username());
        UserDO user = getByUsername(req.username());
        if (user == null || !encoder.matches(req.password(), user.getPassword())) {
            attemptService.recordFailure(req.username());
            throw new BusinessException(ErrorCode.LOGIN_FAILED);
        }
        if (user.getStatus() == null || user.getStatus() == 0) {
            throw new BusinessException(ErrorCode.USER_DISABLED);
        }
        attemptService.reset(req.username());
        userMapper.update(null, Wrappers.<UserDO>lambdaUpdate()
                .eq(UserDO::getId, user.getId()).set(UserDO::getLoginTime, java.time.LocalDateTime.now()));
        return new AuthResponse(tokenProvider.generate(user.getId(), user.getUsername()),
                AuthResponse.UserInfo.of(user));
    }

    public AuthResponse.UserInfo currentUser(Long userId) {
        return AuthResponse.UserInfo.of(requireUser(userId));
    }

    public List<UserDO> list() {
        List<UserDO> list = userMapper.selectList(Wrappers.<UserDO>lambdaQuery()
                .orderByDesc(UserDO::getId));
        list.forEach(u -> u.setPassword(null));
        return list;
    }

    public AuthResponse.UserInfo create(UserRequests.Create req) {
        if (getByUsername(req.username()) != null) {
            throw new BusinessException(ErrorCode.USER_EXISTS);
        }
        UserDO user = new UserDO();
        user.setUsername(req.username());
        user.setPassword(encoder.encode(req.password()));
        user.setNickname(blank(req.nickname()) ? req.username() : req.nickname());
        user.setRole(blank(req.role()) ? UserDO.ROLE_USER : req.role());
        user.setStatus(1);
        userMapper.insert(user);
        return AuthResponse.UserInfo.of(user);
    }

    @Transactional
    public void update(UserRequests.Update req) {
        UserDO user = requireUser(req.id());
        if (req.nickname() != null) {
            user.setNickname(req.nickname());
        }
        if (!blank(req.role())) {
            user.setRole(req.role());
        }
        if (req.status() != null) {
            // 防止把自己禁用后无人可管理
            if (req.status() == 0 && user.getId().equals(UserContextHolder.getUserId())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "不能禁用当前登录账号");
            }
            user.setStatus(req.status());
        }
        userMapper.updateById(user);
    }

    public void resetPassword(UserRequests.ResetPassword req) {
        if (blank(req.newPassword())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "新密码不能为空");
        }
        UserDO user = requireUser(req.id());
        user.setPassword(encoder.encode(req.newPassword()));
        userMapper.updateById(user);
    }

    /** 删除用户：不能删除自己；用户名有唯一约束，逻辑删除前先改写用户名，以便以后重建同名账号 */
    @Transactional
    public void delete(Long id) {
        UserDO user = requireUser(id);
        if (user.getId().equals(UserContextHolder.getUserId())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "不能删除当前登录账号");
        }
        String name = user.getUsername();
        userMapper.update(null, Wrappers.<UserDO>lambdaUpdate()
                .eq(UserDO::getId, id)
                .set(UserDO::getUsername, name.substring(0, Math.min(name.length(), 50)) + "#deleted#" + id)
                .set(UserDO::getStatus, 0));
        userMapper.deleteById(id);
    }

    /** 本人修改昵称 / 密码 */
    public void updateProfile(Long userId, UserRequests.Profile req) {
        UserDO user = requireUser(userId);
        if (req.nickname() != null) {
            if (blank(req.nickname())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "昵称不能为空");
            }
            user.setNickname(req.nickname());
        }
        if (!blank(req.newPassword())) {
            if (blank(req.oldPassword()) || !encoder.matches(req.oldPassword(), user.getPassword())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "旧密码不正确");
            }
            if (req.newPassword().length() < 6 || req.newPassword().length() > 32) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "新密码长度 6-32 位");
            }
            user.setPassword(encoder.encode(req.newPassword()));
        }
        userMapper.updateById(user);
    }

    private UserDO requireUser(Long id) {
        UserDO user = id == null ? null : userMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        return user;
    }

    private UserDO getByUsername(String username) {
        return userMapper.selectOne(Wrappers.<UserDO>lambdaQuery().eq(UserDO::getUsername, username));
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
