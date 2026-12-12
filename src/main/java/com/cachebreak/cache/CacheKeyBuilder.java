package com.cachebreak.cache;

import com.cachebreak.model.RequestData;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class CacheKeyBuilder {

    public String build(
            RequestData request,
            CacheDecision decision
    ) {
        Objects.requireNonNull(request, "request cannot be null");
        Objects.requireNonNull(decision, "decision cannot be null");

        StringBuilder canonical = new StringBuilder();

        appendPart(canonical, "CACHEBREAK-KEY-V1");
        appendPart(canonical, request.method());
        appendPart(canonical, request.path());

        appendQueryParameters(canonical, request, decision);
        appendHeaders(canonical, request, decision);

        return sha256(canonical.toString());
    }

    private void appendQueryParameters(
            StringBuilder output,
            RequestData request,
            CacheDecision decision
    ) {
        List<String> names = decision.varyQueryParameters()
                .stream()
                .sorted()
                .toList();

        appendPart(output, Integer.toString(names.size()));

        Map<String, List<String>> parameters =
                request.queryParameters();

        for (String name : names) {
            boolean present = parameters.containsKey(name);

            appendPart(output, name);
            appendPart(output, Boolean.toString(present));

            List<String> values = present
                    ? parameters.get(name)
                    : List.of();

            appendValues(output, values);
        }
    }

    private void appendHeaders(
            StringBuilder output,
            RequestData request,
            CacheDecision decision
    ) {
        List<String> names = decision.varyHeaders()
                .stream()
                .map(name -> name.toLowerCase(Locale.ROOT))
                .distinct()
                .sorted()
                .toList();

        appendPart(output, Integer.toString(names.size()));

        for (String name : names) {
            List<String> values =
                    request.headers().allValues(name);

            boolean present = request.headers().contains(name);

            appendPart(output, name);
            appendPart(output, Boolean.toString(present));

            appendValues(output, values);
        }
    }

    private void appendValues(
            StringBuilder output,
            List<String> values
    ) {
        Objects.requireNonNull(values, "values cannot be null");

        appendPart(output, Integer.toString(values.size()));

        for (String value : values) {
            appendPart(
                    output,
                    Objects.requireNonNull(value, "value cannot be null")
            );
        }
    }

    /**
     * Length-prefixed serialization prevents delimiter ambiguity.
     */
    private void appendPart(StringBuilder output, String value) {
        Objects.requireNonNull(value, "value cannot be null");

        output.append(value.length())
                .append(':')
                .append(value);
    }

    private String sha256(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8));

            return "cb1:" + HexFormat.of().formatHex(digest);

        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                    "SHA-256 is not available",
                    exception
            );
        }
    }
}