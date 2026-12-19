package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.PortfolioSaveRequest;
import com.exchange.platform.research.api.request.PortfolioStatusRequest;
import com.exchange.platform.research.api.response.PortfolioView;

/**
 * 研究组合主档服务，提供独立于策略和账户的主档维护能力。
 */
public interface PortfolioService {

    /**
     * 按编码或名称、分类和状态分页查询，结果按稳定主键升序排列。
     */
    PageResult<PortfolioView> list(String keyword, String category, String status, int pageNo, int pageSize);

    /**
     * 查询主档详情；不存在时明确拒绝。
     */
    PortfolioView get(long id);

    /**
     * 创建默认启用的研究组合，并校验可选的已发布指数基准。
     */
    PortfolioView create(PortfolioSaveRequest request);

    /**
     * 按读取时的 revision 完整更新主档，可选字段允许清空，编码保持不变。
     */
    PortfolioView update(long id, PortfolioSaveRequest request);

    /**
     * 按读取时的 revision 启停组合，保留主档及历史引用。
     */
    PortfolioView changeStatus(long id, PortfolioStatusRequest request);
}
