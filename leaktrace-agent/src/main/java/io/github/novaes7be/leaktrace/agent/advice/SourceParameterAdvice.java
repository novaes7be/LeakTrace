package io.github.novaes7be.leaktrace.agent.advice;

import io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge;
import net.bytebuddy.asm.Advice;

/** Na entrada de método ou construtor: marca o parâmetro {@code @Sensitive}. */
public final class SourceParameterAdvice {

    private SourceParameterAdvice() {
    }

    @Advice.OnMethodEnter(suppress = Throwable.class)
    static void enter(@Advice.AllArguments Object[] arguments, @ParameterIndex int index,
                      @TypeName String type, @ActionName String action, @OriginName String origin) {
        LeakTraceBridge.mark(arguments[index], type, action, origin);
    }
}
