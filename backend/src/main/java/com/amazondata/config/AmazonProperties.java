package com.amazondata.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 业务配置项（application.yml 中 amazon.* 前缀）。
 *
 * @param excelPath       基本信息同步所用的 Excel 路径
 * @param orderImportLock 订单导入使用的数据库命名锁
 */
@ConfigurationProperties(prefix = "amazon")
public record AmazonProperties(String excelPath, String orderImportLock) {
}