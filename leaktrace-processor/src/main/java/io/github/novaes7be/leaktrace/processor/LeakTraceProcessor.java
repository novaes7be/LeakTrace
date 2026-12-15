package io.github.novaes7be.leaktrace.processor;

import java.util.Set;
import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.Messager;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Name;
import javax.lang.model.element.RecordComponentElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;

/**
 * Valida o uso de {@code @Sensitive} e {@code @Ignore} no build do usuário.
 *
 * <ul>
 *   <li>Erro: {@code @Sensitive} em tipo que o agente não marca (só texto: {@code CharSequence},
 *       {@code char[]}, {@code byte[]}), ou em método {@code void}.</li>
 *   <li>Aviso: {@code @Sensitive} e {@code @Ignore} no mesmo elemento (o {@code @Ignore} vence).</li>
 *   <li>Aviso: {@code @Sensitive} em campo de classe comum; o agente marca parâmetros, retornos e
 *       componentes de record, não leitura de campo.</li>
 *   <li>Aviso: {@code toString} que expõe um campo sensível (ver {@link ToStringCheck}).</li>
 * </ul>
 *
 * <p>Trabalha só com nomes e espelhos de anotação: não carrega classes do usuário nem as anotações.
 * Num record, a anotação do componente é copiada pelo javac para campo, parâmetro do construtor e
 * accessor; o diagnóstico sai uma vez, no componente.
 */
@SupportedAnnotationTypes({LeakTraceProcessor.SENSITIVE, LeakTraceProcessor.IGNORE})
public final class LeakTraceProcessor extends AbstractProcessor {

    static final String SENSITIVE = "io.github.novaes7be.leaktrace.annotations.Sensitive";
    static final String IGNORE = "io.github.novaes7be.leaktrace.annotations.Ignore";

    private ToStringCheck toStringCheck;

    @Override
    public synchronized void init(ProcessingEnvironment environment) {
        super.init(environment);
        toStringCheck = ToStringCheck.create(environment);
    }

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
        TypeElement sensitive = processingEnv.getElementUtils().getTypeElement(SENSITIVE);
        if (sensitive == null) {
            return false;
        }
        for (Element element : round.getElementsAnnotatedWith(sensitive)) {
            if (!isRecordCopy(element)) {
                check(element);
            }
        }
        return false;
    }

    private void check(Element element) {
        Messager messager = processingEnv.getMessager();
        AnnotationMirror annotation = mirror(element, SENSITIVE);
        TypeMirror type = valueType(element);
        if (type == null || !isText(type)) {
            messager.printMessage(Diagnostic.Kind.ERROR, "@Sensitive em " + describe(type)
                + ": o LeakTrace só rastreia texto (CharSequence, char[], byte[]). Anote o valor de texto", element,
                annotation);
            return;
        }
        if (mirror(element, IGNORE) != null) {
            messager.printMessage(Diagnostic.Kind.WARNING,
                "@Sensitive e @Ignore no mesmo elemento: o @Ignore vence e o valor não é marcado", element, annotation);
        }
        if (element.getKind() == ElementKind.FIELD) {
            messager.printMessage(Diagnostic.Kind.WARNING, "@Sensitive em campo de classe ainda não é rastreado; "
                + "anote o parâmetro do construtor ou o getter (ou use um record)", element, annotation);
        }
        if (element.getKind() == ElementKind.FIELD || element.getKind() == ElementKind.RECORD_COMPONENT) {
            toStringCheck.check(element);
        }
    }

    /** Campo, accessor ou parâmetro do construtor que o javac gerou a partir de um componente anotado. */
    private boolean isRecordCopy(Element element) {
        Element owner = element.getKind() == ElementKind.PARAMETER
            ? element.getEnclosingElement().getEnclosingElement() : element.getEnclosingElement();
        if (owner == null || owner.getKind() != ElementKind.RECORD
            || element.getKind() == ElementKind.RECORD_COMPONENT) {
            return false;
        }
        Name name = element.getSimpleName();
        if (element.getKind() == ElementKind.PARAMETER
            && element.getEnclosingElement().getKind() != ElementKind.CONSTRUCTOR) {
            return false;
        }
        if (element.getKind() == ElementKind.METHOD && !((ExecutableElement) element).getParameters().isEmpty()) {
            return false;
        }
        for (RecordComponentElement component : ((TypeElement) owner).getRecordComponents()) {
            if (component.getSimpleName().contentEquals(name) && mirror(component, SENSITIVE) != null) {
                return true;
            }
        }
        return false;
    }

    private static TypeMirror valueType(Element element) {
        if (element instanceof ExecutableElement method) {
            return method.getReturnType().getKind() == TypeKind.VOID ? null : method.getReturnType();
        }
        return element.asType();
    }

    private boolean isText(TypeMirror type) {
        if (type.getKind() == TypeKind.ARRAY) {
            TypeKind component = ((ArrayType) type).getComponentType().getKind();
            return component == TypeKind.CHAR || component == TypeKind.BYTE;
        }
        Types types = processingEnv.getTypeUtils();
        TypeElement charSequence = processingEnv.getElementUtils().getTypeElement("java.lang.CharSequence");
        return type.getKind() == TypeKind.DECLARED && types.isAssignable(types.erasure(type), charSequence.asType());
    }

    private static String describe(TypeMirror type) {
        return type == null ? "método void" : "tipo " + type;
    }

    static AnnotationMirror mirror(Element element, String name) {
        for (AnnotationMirror annotation : element.getAnnotationMirrors()) {
            if (((TypeElement) annotation.getAnnotationType().asElement()).getQualifiedName().contentEquals(name)) {
                return annotation;
            }
        }
        return null;
    }
}
