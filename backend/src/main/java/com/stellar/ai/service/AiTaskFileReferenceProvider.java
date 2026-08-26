package com.stellar.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.ai.entity.AiTask;
import com.stellar.ai.mapper.AiTaskMapper;
import com.stellar.system.service.FileReferenceProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/**
 * ai 模块文件引用：AI 任务产物文件（ai_task.file_id，图片/视频/语音等生成结果）。
 */
@Component
@RequiredArgsConstructor
public class AiTaskFileReferenceProvider implements FileReferenceProvider {

    private final AiTaskMapper aiTaskMapper;

    @Override
    public List<String> findReferences(Collection<Long> fileIds) {
        return aiTaskMapper.selectList(new LambdaQueryWrapper<AiTask>()
                        .in(AiTask::getFileId, fileIds)).stream()
                .map(t -> "AI任务#" + t.getId())
                .collect(Collectors.toList());
    }
}
