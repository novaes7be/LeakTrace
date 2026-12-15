package io.github.novaes7be.leaktrace.processor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringWriter;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;

/** Compila fontes em memória com o processor e confere os diagnósticos. */
class LeakTraceProcessorTest {

    private static final String IMPORTS = "import io.github.novaes7be.leaktrace.annotations.*;\n";

    @Test
    void textTypesCompileClean() {
        Result result = compile("""
            record Customer(String name, @Sensitive(type = SensitiveType.CPF) String cpf) {}
            class Service {
                Service(@Sensitive(type = SensitiveType.TOKEN) CharSequence token) {}
                @Sensitive(type = SensitiveType.PASSWORD) char[] password() { return new char[0]; }
                void store(@Sensitive(type = SensitiveType.API_KEY) byte[] key) {}
            }
            """);

        assertTrue(result.success(), result.toString());
        assertEquals(List.of(), result.messages(), result.toString());
    }

    @Test
    void nonTextTypeIsACompileError() {
        Result result = compile("""
            class Account {
                Account(@Sensitive(type = SensitiveType.CREDIT_CARD) long number) {}
                @Sensitive(type = SensitiveType.TOKEN) void rotate() {}
                @Sensitive(type = SensitiveType.CPF) java.util.Optional<String> cpf() { return null; }
            }
            record Holder(@Sensitive(type = SensitiveType.CPF) Integer cpf) {}
            """);

        assertTrue(!result.success(), result.toString());
        assertEquals(4, result.count(Diagnostic.Kind.ERROR), result.toString());
        assertTrue(result.has(Diagnostic.Kind.ERROR, "tipo long"), result.toString());
        assertTrue(result.has(Diagnostic.Kind.ERROR, "método void"), result.toString());
        assertTrue(result.has(Diagnostic.Kind.ERROR, "java.util.Optional<java.lang.String>"), result.toString());
        assertTrue(result.has(Diagnostic.Kind.ERROR, "java.lang.Integer"), result.toString());
    }

    @Test
    void sensitiveAndIgnoreTogetherWarn() {
        Result result = compile("""
            class Form {
                void submit(@Sensitive(type = SensitiveType.CPF) @Ignore(reason = "teste") String cpf) {}
            }
            """);

        assertTrue(result.success(), result.toString());
        assertTrue(result.has(Diagnostic.Kind.WARNING, "@Sensitive e @Ignore"), result.toString());
    }

    @Test
    void plainFieldWarnsThatItIsNotTracked() {
        Result result = compile("""
            class Person {
                @Sensitive(type = SensitiveType.CPF) private String cpf;
            }
            """);

        assertTrue(result.success(), result.toString());
        assertTrue(result.has(Diagnostic.Kind.WARNING, "campo de classe ainda não é rastreado"), result.toString());
    }

    @Test
    void toStringExposingTheFieldWarns() {
        Result result = compile("""
            class Person {
                @Sensitive(type = SensitiveType.CPF) private String cpf;
                private String name;
                public String getCpf() { return cpf; }
                @Override public String toString() { return "Person[" + name + ", " + this.cpf + "]"; }
            }
            class ViaGetter {
                @Sensitive(type = SensitiveType.CPF) private String cpf;
                public String getCpf() { return cpf; }
                @Override public String toString() { return "ViaGetter[" + getCpf() + "]"; }
            }
            record Customer(String name, @Sensitive(type = SensitiveType.CPF) String cpf) {
                @Override public String toString() { return name + " " + cpf(); }
            }
            """);

        assertEquals(3, result.count(Diagnostic.Kind.WARNING, "toString() expõe o campo sensível 'cpf'"),
            result.toString());
    }

    @Test
    void toStringWithoutTheFieldIsQuiet() {
        Result result = compile("""
            record Customer(String name, @Sensitive(type = SensitiveType.CPF) String cpf) {
                @Override public String toString() { return "Customer[" + name + "]"; }
            }
            record Plain(String name, @Sensitive(type = SensitiveType.CPF) String cpf) {}
            """);

        assertEquals(List.of(), result.messages(), result.toString());
    }

    @Test
    void recordComponentIsReportedOnce() {
        Result result = compile("""
            record Holder(@Sensitive(type = SensitiveType.CPF) @Ignore(reason = "teste") String cpf) {
                Holder {
                }
            }
            """);

        assertEquals(1, result.count(Diagnostic.Kind.WARNING, "@Sensitive e @Ignore"), result.toString());
    }

    @Test
    void sourcesWithoutLeakTraceAnnotationsAreIgnored() {
        Result result = compile("class Plain { long id; @Override public String toString() { return \"x\"; } }");

        assertTrue(result.success(), result.toString());
        assertEquals(List.of(), result.messages());
    }

    private static Result compile(String source) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, null);
        URI uri = URI.create("string:///Sample.java");
        JavaFileObject unit = new SimpleJavaFileObject(uri, JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return IMPORTS + source;
            }
        };
        List<String> options = List.of("-proc:only", "-classpath", System.getProperty("java.class.path"));
        JavaCompiler.CompilationTask task = compiler.getTask(new StringWriter(), files, diagnostics, options, null,
            List.of(unit));
        task.setProcessors(List.of(new LeakTraceProcessor()));
        boolean success = task.call();
        List<Message> messages = new ArrayList<>();
        for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics.getDiagnostics()) {
            if (diagnostic.getKind() == Diagnostic.Kind.ERROR || diagnostic.getKind() == Diagnostic.Kind.WARNING) {
                messages.add(new Message(diagnostic.getKind(), diagnostic.getMessage(Locale.ROOT)));
            }
        }
        return new Result(success, messages);
    }

    private record Message(Diagnostic.Kind kind, String text) {
    }

    private record Result(boolean success, List<Message> messages) {

        boolean has(Diagnostic.Kind kind, String fragment) {
            return count(kind, fragment) > 0;
        }

        long count(Diagnostic.Kind kind) {
            return messages.stream().filter(m -> m.kind() == kind).count();
        }

        long count(Diagnostic.Kind kind, String fragment) {
            return messages.stream().filter(m -> m.kind() == kind && m.text().contains(fragment)).count();
        }
    }
}
