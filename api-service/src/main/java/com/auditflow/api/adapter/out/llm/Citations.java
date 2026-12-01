package com.auditflow.api.adapter.out.llm;

import com.auditflow.api.domain.search.Citation;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.ai.document.Document;

/** Formats retrieved chunks as numbered sources for the model and maps them back to citations. */
final class Citations {

    private static final Pattern MARKER = Pattern.compile("\\[(\\d{1,2})]");

    private Citations() {}

    /** Sources as the model sees them: {@code [n]} header with file, document and chunk, then text. */
    static String formatSources(List<Document> documents) {
        var text = new StringBuilder();
        for (int i = 0; i < documents.size(); i++) {
            Document d = documents.get(i);
            var meta = d.getMetadata();
            text.append('[')
                    .append(i + 1)
                    .append("] file ")
                    .append(meta.getOrDefault(HybridDocumentRetriever.FILE_NAME, "unknown"))
                    .append(", document ")
                    .append(meta.get(HybridDocumentRetriever.DOCUMENT_ID))
                    .append(", chunk ")
                    .append(meta.get(HybridDocumentRetriever.CHUNK_INDEX))
                    .append('\n')
                    .append(d.getText())
                    .append("\n\n");
        }
        return text.toString().strip();
    }

    /** One citation per source; {@code cited} when the answer contains its {@code [n]} marker. */
    static List<Citation> of(String answer, List<Document> sources, int snippetChars) {
        Set<Integer> cited = new HashSet<>();
        Matcher m = MARKER.matcher(answer == null ? "" : answer);
        while (m.find()) {
            cited.add(Integer.parseInt(m.group(1)));
        }
        List<Citation> citations = new ArrayList<>(sources.size());
        for (int i = 0; i < sources.size(); i++) {
            Document d = sources.get(i);
            var meta = d.getMetadata();
            String text = d.getText() == null ? "" : d.getText();
            Object chunk = meta.get(HybridDocumentRetriever.CHUNK_INDEX);
            Object file = meta.get(HybridDocumentRetriever.FILE_NAME);
            citations.add(new Citation(
                    i + 1,
                    String.valueOf(meta.get(HybridDocumentRetriever.DOCUMENT_ID)),
                    chunk instanceof Number n ? n.intValue() : 0,
                    file == null ? null : file.toString(),
                    text.length() > snippetChars ? text.substring(0, snippetChars) + "…" : text,
                    d.getScore() == null ? 0.0 : d.getScore(),
                    cited.contains(i + 1)));
        }
        return citations;
    }
}
