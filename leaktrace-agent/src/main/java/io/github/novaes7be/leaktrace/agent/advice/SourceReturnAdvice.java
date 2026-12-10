package io.github.novaes7be.leaktrace.agent.advice;

import io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge;
import net.bytebuddy.asm.Advice;

/** Na saída normal de método {@code @Sensitive}: marca o retorno. */
public final class SourceReturnAdvice {

    private SourceReturnAdvice() {
    }

    @Advice.OnMethodExit(suppress = Throwable.class)
    static void exit(@Advice.Return Object value, @TypeName String type, @ActionName String action,
                     @OriginName String origin) {
        LeakTraceBridge.mark(value, type, action, origin);
    }
}
