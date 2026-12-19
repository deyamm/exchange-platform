package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 归属research的当前可编辑配置和保存时范围快照，不承担历史版本库。 */
@Data
@TableName("portfolio_asset_allocation")
public class AssetAllocation {
    @TableId
    private Long portfolioId;
    private Long revision;
    private String configurationJson;
    private String resolvedScopeJson;
    private LocalDateTime updatedAt;
}
