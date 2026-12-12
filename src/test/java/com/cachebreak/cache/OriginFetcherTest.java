package com.cachebreak.cache;

import com.cachebreak.model.HeaderBag;
import com.cachebreak.model.RequestData;
import com.cachebreak.model.ResponseData;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class OriginFetcherTest {

    private RequestData request() {
        return new RequestData(
                "GET", "/home", Map.of(), new HeaderBag(), ""
        );
    }

    @Test
    void forwardsRequestToFetcher() throws IOException {
        RequestData expectedRequest = request();
        AtomicReference<RequestData> received =
                new AtomicReference<>();

        ResponseData expectedResponse =
                new ResponseData(200, new HeaderBag(), "Origin");

        OriginFetcher fetcher = receivedRequest -> {
            received.set(receivedRequest);
            return expectedResponse;
        };

        ResponseData actual = fetcher.fetch(expectedRequest);

        assertSame(expectedRequest, received.get());
        assertSame(expectedResponse, actual);
    }

    @Test
    void propagatesOriginIOException() {
        OriginFetcher fetcher = receivedRequest -> {
            throw new IOException("Origin unavailable");
        };

        IOException exception = assertThrows(
                IOException.class,
                () -> fetcher.fetch(request())
        );

        assertEquals("Origin unavailable", exception.getMessage());
    }
}