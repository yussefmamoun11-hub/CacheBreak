"use strict";

document.addEventListener("DOMContentLoaded", () => {
    const pageTitles = {
        dashboard: "Dashboard",
        cache: "Cache Inspector",
        timeline: "Timeline",
        attacks: "Attack Simulator"
    };

    function showPage(pageName) {
        if (!pageTitles[pageName]) return;

        document.querySelectorAll(".page").forEach(page => {
            page.hidden = page.id !== `${pageName}-page`;
            page.classList.toggle("active", !page.hidden);
        });

        document.querySelectorAll(".nav-item").forEach(button => {
            button.classList.toggle(
                "active",
                button.dataset.page === pageName
            );
        });

        document.getElementById("page-title").textContent =
            pageTitles[pageName];
    }

    document.querySelectorAll("[data-page]").forEach(button => {
        button.addEventListener("click", () => {
            showPage(button.dataset.page);
        });
    });

    document.querySelectorAll("[data-page-link]").forEach(button => {
        button.addEventListener("click", () => {
            showPage(button.dataset.pageLink);
        });
    });

    // Controls remain intentionally inactive until API integration.
    document.querySelectorAll("[data-mode], [data-action]").forEach(button => {
        button.addEventListener("click", event => {
            event.preventDefault();
            console.info("Backend integration pending for this control.");
        });
    });
});