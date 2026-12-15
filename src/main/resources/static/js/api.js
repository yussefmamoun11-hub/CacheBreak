"use strict";

/*
 * CacheBreak API adapter.
 * Endpoints are intentionally not called until the backend contract is approved.
 */
window.CacheBreakAPI = Object.freeze({
    baseUrl: "http://127.0.0.1:8082/api",

    async request(path, options = {}) {
        const response = await fetch(`${this.baseUrl}${path}`, {
            ...options,
            headers: {
                "Content-Type": "application/json",
                ...(options.headers || {})
            }
        });

        if (!response.ok) {
            throw new Error(`API request failed: ${response.status}`);
        }

        return response.json();
    },

    getHealth() {
        return this.request("/health");
    },

    getDashboard() {
        return this.request("/dashboard");
    },

    getCache() {
        return this.request("/cache");
    },

    getTimeline() {
        return this.request("/timeline");
    },

    clearCache() {
        return this.request("/cache/clear", { method: "POST" });
    },

    setMode(mode) {
        return this.request("/mode", {
            method: "POST",
            body: JSON.stringify({ mode })
        });
    }
});