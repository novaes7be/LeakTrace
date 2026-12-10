package io.github.novaes7be.leaktrace.sinks;

import io.github.novaes7be.leaktrace.core.sink.InterceptionPoint;
import io.github.novaes7be.leaktrace.core.sink.Sink;
import io.github.novaes7be.leaktrace.core.sink.SinkInvocation;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Corpo de resposta escrito direto no Servlet, fora do Jackson.
 *
 * <ul>
 *   <li>{@code ServletOutputStream}: {@code write(byte[])}, {@code write(byte[], int, int)},
 *       {@code print(String)}. Bytes são lidos como ISO-8859-1 (um char por byte, sem perda) para a
 *       busca por conteúdo; valores marcados não ASCII não são achados assim.</li>
 *   <li>Writer do Tomcat ({@code CoyoteWriter}, o de {@code getWriter()} no Spring Boot):
 *       {@code write} com {@code String} ou {@code char[]}. Writers de outros containers ficam de
 *       fora; instrumentar {@code java.io.PrintWriter} pegaria escrita que não é HTTP.</li>
 * </ul>
 *
 * <p>MASK troca o trecho e ajusta {@code off}/{@code len}; BLOCK não escreve o trecho. Um valor
 * dividido entre duas escritas não é achado.
 */
public final class ServletBodySink implements Sink {

    public static final String ID = "http.servlet";
    static final String OUTPUT_STREAM = "jakarta.servlet.ServletOutputStream";
    static final String TOMCAT_WRITER = "org.apache.catalina.connector.CoyoteWriter";
    private static final List<InterceptionPoint> POINTS = List.of(
        point(OUTPUT_STREAM, "write", "([B)V"),
        point(OUTPUT_STREAM, "write", "([BII)V"),
        point(OUTPUT_STREAM, "print", "(Ljava/lang/String;)V"),
        point(TOMCAT_WRITER, "write", "(Ljava/lang/String;)V"),
        point(TOMCAT_WRITER, "write", "(Ljava/lang/String;II)V"),
        point(TOMCAT_WRITER, "write", "([C)V"),
        point(TOMCAT_WRITER, "write", "([CII)V"));

    @Override
    public String id() {
        return ID;
    }

    @Override
    public SinkType type() {
        return SinkType.HTTP_RESPONSE;
    }

    @Override
    public List<InterceptionPoint> interceptionPoints() {
        return POINTS;
    }

    @Override
    public SinkOutcome inspect(SinkInvocation invocation) {
        try {
            int count = invocation.argumentCount();
            if (count == 0) {
                return SinkOutcome.clean();
            }
            Object data = invocation.argument(0);
            boolean ranged = count == 3;
            int off = ranged ? (Integer) invocation.argument(1) : 0;
            CharSequence text;
            if (data instanceof byte[] bytes) {
                int len = ranged ? (Integer) invocation.argument(2) : bytes.length;
                text = new String(bytes, off, len, StandardCharsets.ISO_8859_1);
            } else if (data instanceof char[] chars) {
                text = new String(chars, off, ranged ? (Integer) invocation.argument(2) : chars.length);
            } else if (data instanceof String string) {
                text = ranged ? string.substring(off, off + (Integer) invocation.argument(2)) : string;
            } else {
                return SinkOutcome.clean();
            }
            SinkOutcome outcome = SinkSupport.inspectText(invocation, ID, SinkType.HTTP_RESPONSE, data, text);
            return outcome instanceof SinkOutcome.Replace replace ? arguments(replace, data, ranged) : outcome;
        } catch (Throwable error) {
            return SinkOutcome.clean();
        }
    }

    /** Converte o trecho mascarado para o tipo e a forma ({@code off}/{@code len}) da chamada. */
    private static SinkOutcome arguments(SinkOutcome.Replace replace, Object data, boolean ranged) {
        String masked = (String) replace.replacements().get(0);
        Object value;
        int length;
        if (data instanceof byte[]) {
            byte[] bytes = masked.getBytes(StandardCharsets.ISO_8859_1);
            value = bytes;
            length = bytes.length;
        } else if (data instanceof char[]) {
            value = masked.toCharArray();
            length = masked.length();
        } else {
            value = masked;
            length = masked.length();
        }
        Map<Integer, Object> args = ranged ? Map.of(0, value, 1, 0, 2, length) : Map.of(0, value);
        return new SinkOutcome.Replace(replace.events(), args);
    }

    private static InterceptionPoint point(String type, String method, String descriptor) {
        return new InterceptionPoint(type, method, Optional.of(descriptor), true);
    }
}
