package com.exchange.platform.research.mapper;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** Candidate observations are separate from registered-version checks and never own executable bytes. */
public interface StrategyCandidateCheckMapper {
    /** Append a bounded summary after the remote call; no long transaction or candidate artifact storage. */
    @Insert("INSERT INTO research_strategy_candidate_check(id,implementation_code,version,digest,result_json,checked_at) "
        + "VALUES(#{id},#{code},#{version},#{digest},#{result},#{time})")
    int record(@Param("id") String id, @Param("code") String code, @Param("version") String version,
            @Param("digest") String digest, @Param("result") String result, @Param("time") LocalDateTime time);

    /** Read the original summary without Python or executing the candidate again. */
    @Select("SELECT result_json FROM research_strategy_candidate_check WHERE id=#{id}")
    String original(@Param("id") String id);
}
