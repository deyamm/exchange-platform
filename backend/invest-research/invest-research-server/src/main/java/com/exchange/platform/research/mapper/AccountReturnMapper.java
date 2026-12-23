package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.AccountReturn;
import org.apache.ibatis.annotations.Mapper;

/** 只访问H所属收益原事实表；事务与归属校验在Service。 */
@Mapper
public interface AccountReturnMapper extends BaseMapper<AccountReturn> {
}
