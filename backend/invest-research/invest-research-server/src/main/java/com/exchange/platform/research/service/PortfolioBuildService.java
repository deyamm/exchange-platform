package com.exchange.platform.research.service;

import com.exchange.platform.research.api.request.PortfolioBuildRequest;
import com.exchange.platform.research.api.response.PortfolioBuildConfirmationView;
import com.exchange.platform.research.api.response.PortfolioBuildPreviewView;

/** 手工预览与显式确认，不提供完整历史目标查询。 */
public interface PortfolioBuildService {

    /** 从当前完整可信范围生成带有效期的服务端预览。 */
    PortfolioBuildPreviewView preview(long id, PortfolioBuildRequest request);

    /** 读取本次预览原输入结果，不重新取数计算。 */
    PortfolioBuildPreviewView getPreview(long id, String previewId);

    /** 确认服务端预览，原子生成不可变版本和目标，重复返回原回执。 */
    PortfolioBuildConfirmationView confirm(long id, String previewId);
}
