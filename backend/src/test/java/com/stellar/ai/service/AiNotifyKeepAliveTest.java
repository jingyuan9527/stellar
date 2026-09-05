package com.stellar.ai.service;

import com.stellar.ai.vo.AiNotifyMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;

/**
 * {@link AiNotifyKeepAlive} 单测：心跳仅向频道发通配 ping，
 * 不携带真实 subject/taskId（SSE 按 subject 精确投递，"*" 不会打扰任何浏览器）。
 */
@ExtendWith(MockitoExtension.class)
class AiNotifyKeepAliveTest {

    @Mock
    private AiNotifyPublisher publisher;

    @Test
    void 心跳发布通配ping消息() {
        new AiNotifyKeepAlive(publisher).beat();
        verify(publisher).publish(new AiNotifyMessage("*", "ping", null, "ping"));
    }
}
