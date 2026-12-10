package io.github.novaes7be.leaktrace.agent.bridge;

import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.sink.InterceptionPoint;
import io.github.novaes7be.leaktrace.core.sink.SinkInvocation;
import io.github.novaes7be.leaktrace.core.sink.SinkPolicy;
import io.github.novaes7be.leaktrace.core.taint.TaintLookup;

/**
 * {@link SinkInvocation} sobre o array de argumentos da chamada interceptada, sem cópia. Vive só
 * durante o {@code inspect}; o call site é calculado sob demanda.
 */
final class BridgeInvocation implements SinkInvocation {

    private final InterceptionPoint point;
    private final Object[] arguments;
    private final TaintLookup taint;
    private final SinkPolicy policy;
    private CodeLocation callSite;

    BridgeInvocation(InterceptionPoint point, Object[] arguments, TaintLookup taint, SinkPolicy policy) {
        this.point = point;
        this.arguments = arguments;
        this.taint = taint;
        this.policy = policy;
    }

    @Override
    public InterceptionPoint point() {
        return point;
    }

    @Override
    public int argumentCount() {
        return arguments.length;
    }

    @Override
    public Object argument(int index) {
        return arguments[index];
    }

    @Override
    public CodeLocation callSite() {
        if (callSite == null) {
            callSite = CallSites.find(point.className());
        }
        return callSite;
    }

    @Override
    public TaintLookup taint() {
        return taint;
    }

    @Override
    public SinkPolicy policy() {
        return policy;
    }
}
