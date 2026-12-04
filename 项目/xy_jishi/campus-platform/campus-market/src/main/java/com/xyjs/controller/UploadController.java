package com.xyjs.controller;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.StrUtil;
import com.xyjs.dto.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

/**
 * 图片上传接口：本地图片的上传与删除。
 */
@Slf4j
@RestController
@RequestMapping("upload")
public class UploadController {

    /** 本地图片保存目录，由配置文件指定，便于项目改名或部署后调整。 */
    @Value("${xyjs.upload-dir}")
    private String uploadDir;

    /** 上传探店笔记图片 */
    @PostMapping("blog")
    public Result uploadImage(@RequestParam("file") MultipartFile image) {
        return saveImage(image);
    }

    /**
     * 通用本地图片上传，供头像、论坛帖子和探店笔记共用。
     */
    @PostMapping("image")
    public Result uploadLocalImage(@RequestParam("file") MultipartFile image) {
        return saveImage(image);
    }

    /**
     * 保存图片到 Nginx 静态目录。
     */
    private Result saveImage(MultipartFile image) {
        try {
            String originalFilename = image.getOriginalFilename();
            String fileName = createNewFileName(originalFilename);
            image.transferTo(new File(uploadDir, fileName));
            log.debug("文件上传成功，{}", fileName);
            return Result.ok(fileName);
        } catch (IOException e) {
            throw new RuntimeException("文件上传失败", e);
        }
    }

    /** 删除探店笔记图片 */
    @DeleteMapping("/blog/delete")
    public Result deleteBlogImg(@RequestParam("name") String filename) {
        return deleteImage(filename);
    }

    /**
     * 删除本地上传图片，兼容带 /imgs 前缀的旧路径。
     */
    @DeleteMapping("/image")
    public Result deleteLocalImage(@RequestParam("name") String filename) {
        return deleteImage(filename);
    }

    /**
     * 校验并删除本地图片文件。
     */
    private Result deleteImage(String filename) {
        String normalized = filename.replace("/imgs", "").replace("\\imgs", "");
        File file = new File(uploadDir, normalized.replaceFirst("^[/\\\\]+", ""));
        if (file.isDirectory()) {
            return Result.fail("错误的文件名称");
        }
        FileUtil.del(file);
        return Result.ok();
    }

    /** 生成随机文件名，按哈希分目录存储 */
    private String createNewFileName(String originalFilename) {
        // 获取后缀
        String suffix = StrUtil.subAfter(originalFilename, ".", true);
        // 生成目录
        String name = UUID.randomUUID().toString();
        int hash = name.hashCode();
        int d1 = hash & 0xF;
        int d2 = (hash >> 4) & 0xF;
        // 判断目录是否存在
        File dir = new File(uploadDir, StrUtil.format("/blogs/{}/{}", d1, d2));
        if (!dir.exists()) {
            dir.mkdirs();
        }
        // 生成文件名
        return StrUtil.format("/blogs/{}/{}/{}.{}", d1, d2, name, suffix);
    }
}
