package com.exchange.platform.research.entity;

import lombok.Getter;
import lombok.Setter;

/** 独立原字节行，避免Mapper把byte[]返回类型解释为多行集合。 */
@Getter
@Setter
public class StrategyArtifact {
    private byte[] content;
}
