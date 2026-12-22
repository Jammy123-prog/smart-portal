package com.smartportal.config;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.security.UserDO;
import com.smartportal.security.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** 首次启动自动创建管理员账号，密码取自环境变量 PORTAL_ADMIN_PASSWORD，默认 admin123 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements ApplicationRunner {

    private final UserMapper userMapper;
    private final PasswordEncoder encoder;

    @Override
    public void run(ApplicationArguments args) {
        Long count = userMapper.selectCount(Wrappers.<UserDO>lambdaQuery().eq(UserDO::getUsername, "admin"));
        if (count != null && count > 0) {
            return;
        }
        UserDO admin = new UserDO();
        admin.setUsername("admin");
        admin.setPassword(encoder.encode(System.getenv().getOrDefault("PORTAL_ADMIN_PASSWORD", "admin123")));
        admin.setNickname("管理员");
        admin.setRole(UserDO.ROLE_ADMIN);
        admin.setStatus(1);
        userMapper.insert(admin);
        log.info("已创建默认管理员账号 admin（请登录后尽快修改密码）");
    }
}
