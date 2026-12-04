package com.xyjs.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 统一响应结果：成功/失败标志、数据、错误信息与总数。
 */
@Data
@NoArgsConstructor

public class Result<T> {
    private Boolean success;
    private String errorMsg;
    private T data;
    private Long total;

    public Result(Boolean success, String errorMsg, T data, Long total) {
        this.success = success;
        this.errorMsg = errorMsg;
        this.data = data;
        this.total = total;
    }

    public static <T> Result<T> ok(){
        return new Result<>(true, null, null, null);
    }
    public static <T> Result<T> ok(T data){
        return new Result<>(true, null, data, null);
    }
    public static <T> Result<List<T>> okPage(List<T> data, Long total){
        return new Result<>(true, null, data, total);
    }
    public static <T> Result<T> fail(String errorMsg){
        return new Result<>(false, errorMsg, null, null);
    }
}
