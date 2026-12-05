package com.xyjs.controller;

import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * 图片上传接口：本地图片的上传与删除。
 */
@Slf4j
@RestController
@RequestMapping("/upload")
public class UploadController {

    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/png",
            "image/gif",
            "image/webp"
    );

    private static final byte[] JPEG_SIGNATURE = {
            (byte) 0xFF, (byte) 0xD8, (byte) 0xFF
    };
    private static final byte[] PNG_SIGNATURE = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };
    private static final byte[] GIF87A_SIGNATURE = "GIF87a".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] GIF89A_SIGNATURE = "GIF89a".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] RIFF_SIGNATURE = "RIFF".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] WEBP_SIGNATURE = "WEBP".getBytes(StandardCharsets.US_ASCII);

    /**
     * 图片实际保存目录。所有最终路径都必须位于该目录内。
     */
    private final Path uploadRoot;
    private final long maxFilesPerUser;

    public UploadController(@Value("${xyjs.upload-dir}") String uploadDir,
                            @Value("${xyjs.upload-max-files-per-user:200}") long maxFilesPerUser) {
        try {
            this.uploadRoot = Path.of(uploadDir).toAbsolutePath().normalize();
            this.maxFilesPerUser = maxFilesPerUser;
            Files.createDirectories(uploadRoot);
        } catch (Exception e) {
            throw new IllegalStateException("无法初始化图片上传目录：" + uploadDir, e);
        }
    }

    /** 上传探店笔记图片。 */
    @PostMapping("/blog")
    public Result uploadImage(@RequestParam("file") MultipartFile image) {
        return saveImage(image);
    }

    /**
     * 通用本地图片上传，供头像、论坛帖子和探店笔记共用。
     */
    @PostMapping("/image")
    public Result uploadLocalImage(@RequestParam("file") MultipartFile image) {
        return saveImage(image);
    }

    /**
     * 删除本地上传图片。
     * <p>
     * 同时保留 /image 和 /blog/delete 两个 DELETE 路径，兼容旧前端调用；
     * 不再提供 GET 删除入口。
     */
    @DeleteMapping({"/image", "/blog/delete"})
    public Result deleteLocalImage(@RequestParam("name") String filename) {
        return deleteImage(filename);
    }

    private Result saveImage(MultipartFile image) {
        Long userId = currentUserId();
        if (userId == null) {
            return Result.fail("请先登录");
        }
        if (image == null || image.isEmpty()) {
            return Result.fail("请选择要上传的图片");
        }
        if (image.getSize() > MAX_IMAGE_SIZE) {
            return Result.fail("图片大小不能超过 5MB");
        }

        String contentType = image.getContentType();
        if (!StringUtils.hasText(contentType)
                || !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase(Locale.ROOT))) {
            return Result.fail("仅支持 JPG、PNG、GIF、WebP 图片");
        }

        try {
            byte[] content = image.getBytes();
            String extension = detectImageExtension(content);
            if (extension == null) {
                return Result.fail("图片内容与文件格式不匹配");
            }

            Path userDirectory = uploadRoot.resolve("blogs/users/" + userId).normalize();
            if (!userDirectory.startsWith(uploadRoot)) {
                return Result.fail("非法的文件路径");
            }
            if (countUserImages(userDirectory) >= maxFilesPerUser) {
                return Result.fail("每个用户最多保留 " + maxFilesPerUser + " 张图片");
            }

            String relativeName = "blogs/users/" + userId + "/" + UUID.randomUUID() + "." + extension;
            Path target = resolveInsideRoot(relativeName);
            if (target == null) {
                return Result.fail("非法的文件路径");
            }

            Path realRoot = uploadRoot.toRealPath();
            Files.createDirectories(target.getParent());
            Path realParent = target.getParent().toRealPath();
            if (!realParent.startsWith(realRoot)) {
                return Result.fail("非法的文件路径");
            }

            Path finalTarget = realParent.resolve(target.getFileName());
            Files.write(finalTarget, content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            log.info("用户 {} 上传图片成功：{}", userId, relativeName);
            return Result.ok("/" + relativeName);
        } catch (IOException e) {
            log.error("图片上传失败，userId={}", userId, e);
            return Result.fail("图片上传失败");
        }
    }

    private long countUserImages(Path userDirectory) throws IOException {
        if (!Files.isDirectory(userDirectory)) {
            return 0;
        }
        try (Stream<Path> files = Files.list(userDirectory)) {
            return files.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)).count();
        }
    }

    private Result deleteImage(String filename) {
        Long userId = currentUserId();
        if (userId == null) {
            return Result.fail("请先登录");
        }

        String relativeName = normalizeUploadName(filename);
        String ownerPrefix = "blogs/users/" + userId + "/";
        if (relativeName == null || !relativeName.startsWith(ownerPrefix)) {
            return Result.fail("无权删除该文件");
        }

        Path target = resolveInsideRoot(relativeName);
        if (target == null || !Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            return Result.fail("文件不存在");
        }

        try {
            // NOFOLLOW_LINKS 保证普通用户不能通过符号链接删除目录外文件。
            if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                return Result.fail("错误的文件名称");
            }
            Path realRoot = uploadRoot.toRealPath();
            Path realTarget = target.toRealPath();
            if (!realTarget.startsWith(realRoot)) {
                return Result.fail("非法的文件路径");
            }
            Files.delete(realTarget);
            log.info("用户 {} 删除图片成功：{}", userId, relativeName);
            return Result.ok();
        } catch (IOException e) {
            log.error("删除图片失败，userId={}, filename={}", userId, relativeName, e);
            return Result.fail("删除图片失败");
        }
    }

    /**
     * 将前端历史格式统一成相对路径，并拒绝绝对路径和路径穿越。
     */
    private String normalizeUploadName(String filename) {
        if (!StringUtils.hasText(filename)) {
            return null;
        }
        String value = filename.trim();
        int queryIndex = value.indexOf('?');
        if (queryIndex >= 0) {
            value = value.substring(0, queryIndex);
        }
        int fragmentIndex = value.indexOf('#');
        if (fragmentIndex >= 0) {
            value = value.substring(0, fragmentIndex);
        }
        value = value.replace('\\', '/');
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        if (value.startsWith("imgs/")) {
            value = value.substring("imgs/".length());
        }
        try {
            Path normalized = Path.of(value).normalize();
            if (normalized.isAbsolute()) {
                return null;
            }
            String result = normalized.toString().replace('\\', '/');
            if (!StringUtils.hasText(result)
                    || ".".equals(result)
                    || "..".equals(result)
                    || result.startsWith("../")) {
                return null;
            }
            return result;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private Path resolveInsideRoot(String relativeName) {
        try {
            Path target = uploadRoot.resolve(relativeName).normalize();
            return target.startsWith(uploadRoot) ? target : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 不信任原始扩展名和 Content-Type，通过文件头识别真实图片格式。
     */
    private String detectImageExtension(byte[] content) {
        if (startsWith(content, JPEG_SIGNATURE)) {
            return "jpg";
        }
        if (startsWith(content, PNG_SIGNATURE)) {
            return "png";
        }
        if (startsWith(content, GIF87A_SIGNATURE) || startsWith(content, GIF89A_SIGNATURE)) {
            return "gif";
        }
        if (content.length >= 12
                && startsWith(content, RIFF_SIGNATURE)
                && matchesAt(content, 8, WEBP_SIGNATURE)) {
            return "webp";
        }
        return null;
    }

    private boolean startsWith(byte[] content, byte[] signature) {
        return content.length >= signature.length && matchesAt(content, 0, signature);
    }

    private boolean matchesAt(byte[] content, int offset, byte[] signature) {
        if (content.length < offset + signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (content[offset + i] != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private Long currentUserId() {
        UserDTO user = UserHolder.getUser();
        return user == null ? null : user.getId();
    }
}
