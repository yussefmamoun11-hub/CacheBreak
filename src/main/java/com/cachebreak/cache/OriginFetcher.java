package com.cachebreak.cache;

import com.cachebreak.model.RequestData;
import com.cachebreak.model.ResponseData;

import java.io.IOException;

@FunctionalInterface
public interface OriginFetcher {

    ResponseData fetch(RequestData request) throws IOException;
}