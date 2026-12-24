package com.amazondata.inventory.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 忽略 / 取消忽略请求。
 *
 * @param sellerSkuSite SKU 唯一键（seller_sku + 站点简称）
 * @param ignored       true 忽略，false 取消忽略
 */
public record InventoryIgnoreRequest(@JsonProperty("seller_sku_site") String sellerSkuSite,
                                     Boolean ignored) {
}
