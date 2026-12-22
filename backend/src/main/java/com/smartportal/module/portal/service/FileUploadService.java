package com.smartportal.module.portal.service;

import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.config.PortalProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FileUploadService {

    private static final Set<String> EXT = Set.of("png", "jpg", "jpeg", "svg", "webp", "gif");

    private final PortalProperties props;

    public String uploadImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.UPLOAD_TYPE_INVALID, "文件为空");
        }
        String ext = ext(file.getOriginalFilename());
        if (!EXT.contains(ext)) {
            throw new BusinessException(ErrorCode.UPLOAD_TYPE_INVALID);
        }
        String name = LocalDate.now() + "/" + UUID.randomUUID() + "." + ext;
        Path target = Paths.get(props.getUploadDir()).resolve(name);
        try {
            Files.createDirectories(target.getParent());
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "文件保存失败");
        }
        return props.getUploadUrlPrefix() + "/" + name;
    }

    private static String ext(String filename) {
        if (!StringUtils.hasText(filename) || !filename.contains(".")) {
            return "";
        }
        return filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }
}
