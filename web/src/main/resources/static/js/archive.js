(function () {
    'use strict';

    var DELAY = 250;
    var form = document.querySelector('[data-archive-form]');
    var results = document.querySelector('[data-archive-results]');
    if (!form || !results || !window.fetch || !window.DOMParser || !window.AbortController) {
        return;
    }
    var input = form.querySelector('input[name="q"]');
    var composing = false;
    var timer = 0;
    var pending = null;

    function formUrl() {
        var url = new URL(form.action, window.location.href);
        var params = new URLSearchParams();
        new FormData(form).forEach(function (value, name) {
            if (typeof value === 'string' && value !== '') {
                params.append(name, value);
            }
        });
        url.search = params.toString();
        return url;
    }

    function sameOrigin(url) {
        return url.origin === window.location.origin;
    }

    function syncHidden(nextForm) {
        form.querySelectorAll('input[type="hidden"]').forEach(function (old) {
            old.remove();
        });
        if (!nextForm) {
            return;
        }
        nextForm.querySelectorAll('input[type="hidden"]').forEach(function (hidden) {
            form.appendChild(document.importNode(hidden, true));
        });
    }

    function swap(doc) {
        var next = doc.querySelector('[data-archive-results]');
        if (!next) {
            return false;
        }
        var count = results.querySelector('[data-archive-count]');
        var nextCount = next.querySelector('[data-archive-count]');
        var nodes = Array.prototype.map.call(next.childNodes, function (node) {
            if (count && node === nextCount) {
                count.textContent = nextCount.textContent;
                return count;
            }
            return document.importNode(node, true);
        });
        results.replaceChildren.apply(results, nodes);
        syncHidden(doc.querySelector('[data-archive-form]'));
        return true;
    }

    function load(url, fallback) {
        if (pending) {
            pending.abort();
        }
        var controller = new AbortController();
        pending = controller;
        fetch(url.toString(), {
            signal: controller.signal,
            headers: { Accept: 'text/html' },
            credentials: 'same-origin'
        })
            .then(function (response) {
                if (!response.ok) {
                    throw new Error(String(response.status));
                }
                return response.text();
            })
            .then(function (html) {
                if (pending !== controller) {
                    return;
                }
                var doc = new DOMParser().parseFromString(html, 'text/html');
                if (!swap(doc)) {
                    throw new Error('no results');
                }
                pending = null;
                window.history.replaceState(window.history.state, '', url.pathname + url.search);
            })
            .catch(function (error) {
                if (error && error.name === 'AbortError') {
                    return;
                }
                if (pending === controller) {
                    pending = null;
                }
                if (fallback) {
                    fallback();
                }
            });
    }

    function later() {
        window.clearTimeout(timer);
        timer = window.setTimeout(function () {
            if (!composing) {
                load(formUrl());
            }
        }, DELAY);
    }

    function now() {
        window.clearTimeout(timer);
        load(formUrl());
    }

    if (input) {
        input.addEventListener('compositionstart', function () {
            composing = true;
            window.clearTimeout(timer);
        });
        input.addEventListener('compositionend', function () {
            composing = false;
            later();
        });
        input.addEventListener('input', function (event) {
            if (composing || event.isComposing) {
                return;
            }
            later();
        });
    }

    form.querySelectorAll('select').forEach(function (select) {
        select.addEventListener('change', now);
    });

    form.addEventListener('submit', function (event) {
        if (composing) {
            return;
        }
        event.preventDefault();
        window.clearTimeout(timer);
        load(formUrl(), function () {
            form.submit();
        });
    });

    results.addEventListener('click', function (event) {
        if (event.defaultPrevented || event.button !== 0
                || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
            return;
        }
        var link = event.target.closest('a[href]');
        if (!link || !results.contains(link) || !link.closest('.chips, .pager')) {
            return;
        }
        var url = new URL(link.getAttribute('href'), window.location.href);
        if (!sameOrigin(url) || url.pathname !== window.location.pathname) {
            return;
        }
        event.preventDefault();
        window.clearTimeout(timer);
        load(url, function () {
            window.location.assign(url.toString());
        });
    });
}());
