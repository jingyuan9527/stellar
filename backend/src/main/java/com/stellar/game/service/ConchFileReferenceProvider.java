package com.stellar.game.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.game.entity.ConchAnswer;
import com.stellar.game.mapper.ConchAnswerMapper;
import com.stellar.system.service.FileReferenceProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/**
 * game 模块文件引用：海螺预设回答音频（conch_answer.file_id）。
 */
@Component
@RequiredArgsConstructor
public class ConchFileReferenceProvider implements FileReferenceProvider {

    private final ConchAnswerMapper conchAnswerMapper;

    @Override
    public List<String> findReferences(Collection<Long> fileIds) {
        return conchAnswerMapper.selectList(new LambdaQueryWrapper<ConchAnswer>()
                        .in(ConchAnswer::getFileId, fileIds)).stream()
                .map(a -> "海螺回答#" + a.getId())
                .collect(Collectors.toList());
    }
}
