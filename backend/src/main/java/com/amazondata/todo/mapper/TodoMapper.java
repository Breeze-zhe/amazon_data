package com.amazondata.todo.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 待办事项（todo_list）读写。
 */
@Mapper
public interface TodoMapper {

    List<Map<String, Object>> selectList(@Param("pendingOnly") boolean pendingOnly);

    Map<String, Object> selectById(@Param("id") long id);

    int insert(@Param("createDate") LocalDate createDate,
               @Param("content") String content,
               @Param("status") int status,
               @Param("endDate") LocalDate endDate,
               @Param("important") int important,
               @Param("remark") String remark);

    int complete(@Param("id") long id);

    long selectLastInsertId();
}