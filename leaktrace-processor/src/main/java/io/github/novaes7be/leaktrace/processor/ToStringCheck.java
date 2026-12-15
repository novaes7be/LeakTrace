package io.github.novaes7be.leaktrace.processor;

import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;
import java.util.Set;
import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.tools.Diagnostic;

/**
 * Heurística de {@code toString} que expõe um campo sensível.
 *
 * <p>Avisa quando a classe (ou record) do campo declara {@code toString()} e o corpo cita o nome do
 * campo ({@code cpf}, {@code this.cpf}), o accessor ({@code cpf()}) ou o getter ({@code getCpf()}).
 * Não segue chamadas a outros métodos, não vê código gerado (Lombok) e não avisa sobre o
 * {@code toString} implícito do record, que o agente já cobre pela busca por conteúdo. Lê o corpo
 * pela Compiler Tree API; fora do javac (ex.: ECJ) o aviso é omitido.
 */
abstract class ToStringCheck {

    abstract void check(Element field);

    static ToStringCheck create(ProcessingEnvironment environment) {
        try {
            return new TreeCheck(environment, Trees.instance(environment));
        } catch (IllegalArgumentException | LinkageError notJavac) {
            return new ToStringCheck() {
                @Override
                void check(Element field) {
                    // sem acesso ao corpo dos métodos
                }
            };
        }
    }

    private static final class TreeCheck extends ToStringCheck {

        private final ProcessingEnvironment environment;
        private final Trees trees;

        TreeCheck(ProcessingEnvironment environment, Trees trees) {
            this.environment = environment;
            this.trees = trees;
        }

        @Override
        void check(Element field) {
            String name = field.getSimpleName().toString();
            Set<String> names = Set.of(name, "get" + capitalize(name));
            for (Element member : field.getEnclosingElement().getEnclosedElements()) {
                if (member.getKind() == ElementKind.METHOD && member.getSimpleName().contentEquals("toString")
                    && ((ExecutableElement) member).getParameters().isEmpty()) {
                    MethodTree tree = trees.getTree((ExecutableElement) member);
                    if (tree != null && tree.getBody() != null && mentions(tree, names)) {
                        environment.getMessager().printMessage(Diagnostic.Kind.WARNING,
                            "toString() expõe o campo sensível '" + name + "'; omita-o ou mascare", member);
                    }
                }
            }
        }

        private static boolean mentions(MethodTree tree, Set<String> names) {
            Boolean found = new TreeScanner<Boolean, Void>() {
                @Override
                public Boolean visitIdentifier(IdentifierTree node, Void unused) {
                    return names.contains(node.getName().toString());
                }

                @Override
                public Boolean visitMemberSelect(MemberSelectTree node, Void unused) {
                    return names.contains(node.getIdentifier().toString())
                        || Boolean.TRUE.equals(super.visitMemberSelect(node, unused));
                }

                @Override
                public Boolean reduce(Boolean first, Boolean second) {
                    return Boolean.TRUE.equals(first) || Boolean.TRUE.equals(second);
                }
            }.scan(tree.getBody(), null);
            return Boolean.TRUE.equals(found);
        }

        private static String capitalize(String name) {
            return name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
        }
    }
}
