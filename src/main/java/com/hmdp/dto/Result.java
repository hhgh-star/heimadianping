package com.hmdp.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 统一结果返回封装类
 * 用于标准化API接口的响应格式，包含成功状态、错误信息、数据内容和总数
 */

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Result {
    /** 请求是否成功 */
    private Boolean success;
    /** 错误信息，请求失败时返回 */
    private String errorMsg;
    /** 响应数据内容 */
    private Object data;
    /** 数据总数，分页查询时使用 */
    private Long total;
    
    /**
     * 创建成功的结果（无数据）
     * @return 成功的Result对象
     */
    public static Result ok(){
        return new Result(true, null, null, null);
    }
    
    /**
     * 创建成功的结果（携带数据）
     * @param data 响应数据
     * @return 成功的Result对象
     */
    public static Result ok(Object data){
        return new Result(true, null, data, null);
    }
    /**
     * 创建成功的结果（携带数据和总数，适用于分页场景）
     * @param data 响应数据列表
     * @param total 数据总数
     * @return 成功的Result对象
     */
    public static Result ok(List<?> data, Long total){
        return new Result(true, null, data, total);
    }
    /**
     * 创建失败的结果
     * @param errorMsg 错误信息
     * @return 失败的Result对象
     */
    public static Result fail(String errorMsg){
        return new Result(false, errorMsg, null, null);
    }
}
