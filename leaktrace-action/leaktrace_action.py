#!/usr/bin/env python3
"""Prepara o SARIF do LeakTrace para o GitHub.

1. Mapeia cada ``artifactLocation.uri`` (``pacote/Arquivo.java``, relativo à raiz de fontes)
   para o caminho do arquivo no repositório, para o Code Scanning apontar a linha certa.
2. Gera o resumo em Markdown (comentário do PR e resumo do job). O resumo não traz valores,
   nem mascarados: só tipo, sink, local e contagem.
3. Diz se algum resultado atinge a severidade de ``--fail-on``.

Sem dependências além da biblioteca padrão (roda no Python do runner).
"""

import argparse
import json
import os
import sys

MARKER = "<!-- leaktrace-summary -->"
SEVERITIES = ["LOW", "MEDIUM", "HIGH", "CRITICAL"]
SKIP_DIRS = {".git", "target", "build", "node_modules", ".gradle", ".idea", "out"}
MAX_ROWS = 50


def index_sources(root):
    """Caminhos relativos (com ``/``) de todos os ``.java`` sob ``root``, fora de diretórios de build."""
    found = []
    for directory, subdirs, files in os.walk(root):
        subdirs[:] = sorted(d for d in subdirs if d not in SKIP_DIRS)
        for name in files:
            if name.endswith(".java"):
                path = os.path.relpath(os.path.join(directory, name), root)
                found.append(path.replace(os.sep, "/"))
    return found


def resolve(uri, sources):
    """Caminho no repositório para ``uri``; ``None`` se não achar ou se houver ambiguidade."""
    matches = [path for path in sources if path == uri or path.endswith("/" + uri)]
    if len(matches) > 1:
        main = [path for path in matches if "/src/main/" in "/" + path]
        matches = main if len(main) == 1 else matches
    return matches[0] if len(matches) == 1 else None


def map_locations(node, sources, cache):
    """Reescreve, no lugar, todo ``artifactLocation.uri`` achado; devolve quantos não foram achados."""
    missing = 0
    if isinstance(node, dict):
        artifact = node.get("artifactLocation")
        if isinstance(artifact, dict) and isinstance(artifact.get("uri"), str):
            uri = artifact["uri"]
            if uri not in cache:
                cache[uri] = resolve(uri, sources)
            if cache[uri] is None:
                missing += 1
            else:
                artifact["uri"] = cache[uri]
        for value in node.values():
            missing += map_locations(value, sources, cache)
    elif isinstance(node, list):
        for value in node:
            missing += map_locations(value, sources, cache)
    return missing


def uri_of(location):
    return location.get("physicalLocation", {}).get("artifactLocation", {}).get("uri")


def relocate(sarif, sources):
    """Call site fora do repositório (código de biblioteca) não aparece no Code Scanning: usa como
    local principal o primeiro passo do fluxo que está no repositório (em geral a origem) e guarda o
    call site original em ``properties.callSite``. Devolve quantos resultados foram realocados."""
    in_repo = set(sources)
    moved = 0
    for result in results(sarif):
        locations = result.get("locations") or []
        if not locations or uri_of(locations[0]) in in_repo:
            continue
        for flow in result.get("codeFlows", []):
            steps = [s.get("location", {}) for t in flow.get("threadFlows", []) for s in t.get("locations", [])]
            target = next((step for step in steps if uri_of(step) in in_repo), None)
            if target is not None:
                logical = (locations[0].get("logicalLocations") or [{}])[0].get("fullyQualifiedName", "?")
                result.setdefault("properties", {})["callSite"] = logical
                relocated = json.loads(json.dumps({k: v for k, v in target.items() if k != "message"}))
                # O Code Scanning exige linha; a origem anotada só tem o arquivo: vale a 1ª linha.
                relocated["physicalLocation"].setdefault("region", {"startLine": 1})
                result["locations"] = [relocated]
                moved += 1
                break
    return moved


def results(sarif):
    return [result for run in sarif.get("runs", []) for result in run.get("results", [])]


def severity(result):
    value = result.get("properties", {}).get("severity", "")
    return value if value in SEVERITIES else "LOW"


def where(result):
    locations = result.get("locations") or [{}]
    location = locations[0]
    physical = location.get("physicalLocation", {})
    uri = physical.get("artifactLocation", {}).get("uri")
    line = physical.get("region", {}).get("startLine")
    via = result.get("properties", {}).get("callSite")
    suffix = " (origem; escrito em `%s`)" % via if via else ""
    if uri:
        return "`%s%s`%s" % (uri, ":%d" % line if line else "", suffix)
    logical = (location.get("logicalLocations") or [{}])[0].get("fullyQualifiedName", "?")
    return "`%s`" % logical


def cell(text):
    return str(text).replace("|", "\\|").replace("\n", " ")


def summary(sarif, fail_on=None):
    found = sorted(results(sarif), key=lambda r: -SEVERITIES.index(severity(r)))
    occurrences = sum(r.get("properties", {}).get("occurrences", 1) for r in found)
    lines = [MARKER, "### LeakTrace"]
    if not found:
        lines.append("Nenhum dado sensível chegou a log, resposta HTTP ou exceção nesta execução.")
        return "\n".join(lines) + "\n"
    lines.append("%d vazamento(s) distinto(s), %d ocorrência(s). Valores omitidos; detalhes no Code Scanning."
                 % (len(found), occurrences))
    if fail_on:
        lines.append("Limite para falhar: `%s`." % fail_on)
    lines += ["", "| Severidade | Dado | Sink | Local | Ocorrências |", "|---|---|---|---|---|"]
    for result in found[:MAX_ROWS]:
        props = result.get("properties", {})
        lines.append("| %s | %s | %s | %s | %d |" % (
            severity(result), cell(props.get("dataType", result.get("ruleId", "?"))),
            cell(props.get("sinkType", "?")), cell(where(result)), props.get("occurrences", 1)))
    if len(found) > MAX_ROWS:
        lines.append("")
        lines.append("Mais %d vazamento(s) no Code Scanning." % (len(found) - MAX_ROWS))
    dropped = sum(run.get("properties", {}).get("dropped", 0) for run in sarif.get("runs", []))
    if dropped:
        lines.append("")
        lines.append("Atenção: %d evento(s) descartados pelo limite de memória do agente." % dropped)
    return "\n".join(lines) + "\n"


def exceeds(sarif, fail_on):
    if not fail_on or fail_on.upper() == "NONE":
        return False
    threshold = SEVERITIES.index(fail_on.upper())
    return any(SEVERITIES.index(severity(r)) >= threshold for r in results(sarif))


def write_output(name, value):
    target = os.environ.get("GITHUB_OUTPUT")
    if target:
        with open(target, "a", encoding="utf-8") as out:
            out.write("%s=%s\n" % (name, value))


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--sarif", required=True, help="SARIF gerado pelo agente")
    parser.add_argument("--out", required=True, help="SARIF com caminhos do repositório")
    parser.add_argument("--summary", required=True, help="arquivo Markdown do resumo")
    parser.add_argument("--root", default=".", help="raiz do repositório")
    parser.add_argument("--fail-on", default="NONE", help="NONE, LOW, MEDIUM, HIGH ou CRITICAL")
    args = parser.parse_args(argv)

    fail_on = args.fail_on.strip().upper() or "NONE"
    if fail_on != "NONE" and fail_on not in SEVERITIES:
        parser.error("--fail-on inválido: %s" % args.fail_on)
    if not os.path.isfile(args.sarif):
        print("::error::SARIF não encontrado: %s (o agente rodou com -Dleaktrace.report.sarif?)" % args.sarif)
        return 2
    with open(args.sarif, encoding="utf-8") as source:
        sarif = json.load(source)

    sources = index_sources(args.root)
    missing = map_locations(sarif, sources, {})
    moved = relocate(sarif, sources)
    if missing:
        print("::notice::%d local(is) do SARIF fora do repositório (código de biblioteca ou gerado); "
              "%d resultado(s) apontados para a origem" % (missing, moved))
    with open(args.out, "w", encoding="utf-8") as out:
        json.dump(sarif, out, ensure_ascii=True, indent=1)
    with open(args.summary, "w", encoding="utf-8") as out:
        out.write(summary(sarif, None if fail_on == "NONE" else fail_on))

    found = results(sarif)
    write_output("results", len(found))
    write_output("exceeds", "true" if exceeds(sarif, fail_on) else "false")
    print("LeakTrace: %d resultado(s); %d local(is) fora do repositório" % (len(found), missing))
    return 0


if __name__ == "__main__":
    sys.exit(main())
