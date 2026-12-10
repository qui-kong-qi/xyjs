package com.xyjs.controller;

import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.utils.UserHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class UploadControllerTest {

    private static final byte[] ONE_PIXEL_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl6j5sAAAAASUVORK5CYII="
    );

    @TempDir
    Path uploadRoot;

    @AfterEach
    void clearUserContext() {
        UserHolder.removeUser();
    }

    @Test
    void shouldStoreImageUnderCurrentUserAndAllowOwnerToDelete() throws Exception {
        UploadController controller = new UploadController(uploadRoot.toString(), 200);
        loginAs(1001L);

        Result uploadResult = controller.uploadLocalImage(
                new MockMultipartFile("file", "avatar.png", "image/png", ONE_PIXEL_PNG));

        assertThat(uploadResult.getSuccess()).isTrue();
        String relativeName = (String) uploadResult.getData();
        assertThat(relativeName).startsWith("/blogs/users/1001/");
        Path savedFile = uploadRoot.resolve(relativeName.substring(1));
        assertThat(savedFile).isRegularFile();

        Result deleteResult = controller.deleteLocalImage("/imgs" + relativeName);
        assertThat(deleteResult.getSuccess()).isTrue();
        assertThat(savedFile).doesNotExist();
    }

    @Test
    void shouldRejectDeleteByAnotherUser() {
        UploadController controller = new UploadController(uploadRoot.toString(), 200);
        loginAs(1001L);
        Result uploadResult = controller.uploadLocalImage(
                new MockMultipartFile("file", "avatar.png", "image/png", ONE_PIXEL_PNG));
        String relativeName = (String) uploadResult.getData();

        loginAs(1002L);
        Result deleteResult = controller.deleteLocalImage(relativeName);

        assertThat(deleteResult.getSuccess()).isFalse();
        assertThat(deleteResult.getErrorMsg()).isEqualTo("无权删除该文件");
        assertThat(uploadRoot.resolve(relativeName.substring(1))).isRegularFile();
    }

    @Test
    void shouldRejectPathTraversal() {
        UploadController controller = new UploadController(uploadRoot.toString(), 200);
        loginAs(1001L);

        Result deleteResult = controller.deleteLocalImage("../../outside.png");

        assertThat(deleteResult.getSuccess()).isFalse();
        assertThat(deleteResult.getErrorMsg()).isEqualTo("无权删除该文件");
    }

    @Test
    void shouldRejectFileWhoseContentDoesNotMatchImageType() {
        UploadController controller = new UploadController(uploadRoot.toString(), 200);
        loginAs(1001L);

        Result uploadResult = controller.uploadLocalImage(
                new MockMultipartFile("file", "fake.png", "image/png", "not-an-image".getBytes()));

        assertThat(uploadResult.getSuccess()).isFalse();
        assertThat(uploadResult.getErrorMsg()).isEqualTo("图片内容与文件格式不匹配");
    }

    @Test
    void shouldRejectImageLargerThanFiveMegabytes() {
        UploadController controller = new UploadController(uploadRoot.toString(), 200);
        loginAs(1001L);
        byte[] content = new byte[5 * 1024 * 1024 + 1];
        System.arraycopy(ONE_PIXEL_PNG, 0, content, 0, 8);

        Result uploadResult = controller.uploadLocalImage(
                new MockMultipartFile("file", "large.png", "image/png", content));

        assertThat(uploadResult.getSuccess()).isFalse();
        assertThat(uploadResult.getErrorMsg()).isEqualTo("图片大小不能超过 5MB");
    }

    @Test
    void shouldExposeDeleteOnlyAndNotGetForFileDeletion() throws Exception {
        DeleteMapping deleteMapping = UploadController.class
                .getMethod("deleteLocalImage", String.class)
                .getAnnotation(DeleteMapping.class);

        assertThat(deleteMapping).isNotNull();
        assertThat(deleteMapping.value()).containsExactlyInAnyOrder("/image", "/blog/delete");
        assertThat(UploadController.class
                .getMethod("deleteLocalImage", String.class)
                .getAnnotation(GetMapping.class)).isNull();
    }

    @Test
    void shouldRejectUploadWhenUserFileQuotaIsReached() {
        UploadController controller = new UploadController(uploadRoot.toString(), 1);
        loginAs(1001L);
        MockMultipartFile image = new MockMultipartFile(
                "file", "avatar.png", "image/png", ONE_PIXEL_PNG);

        assertThat(controller.uploadLocalImage(image).getSuccess()).isTrue();
        Result secondUpload = controller.uploadLocalImage(image);

        assertThat(secondUpload.getSuccess()).isFalse();
        assertThat(secondUpload.getErrorMsg()).isEqualTo("每个用户最多保留 1 张图片");
    }

    private void loginAs(long userId) {
        UserDTO user = new UserDTO();
        user.setId(userId);
        UserHolder.saveUser(user);
    }
}
