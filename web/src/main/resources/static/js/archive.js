(function () {
    'use strict';

    var DELAY = 250;
    var IDLE = 2000;
    var form = document.querySelector('[data-archive-form]');
    var results = document.querySelector('[data-archive-results]');
    if (!form || !results || !window.fetch || !window.DOMParser || !window.AbortController) {
        return;
    }
    var input = form.querySelector('input[name="q"]');
    var composing = false;
    var timer = 0;
    var pending = null;
    var idle = 0;
    var asked = '';
    var shown = '';
    var reported = '';

    var defaults = {};
    form.querySelectorAll('select[data-archive-default]').forEach(function (select) {
        defaults[select.name] = select.getAttribute('data-archive-default');
    });

    function formUrl() {
        var url = new URL(form.action, window.location.href);
        var params = new URLSearchParams();
        var searching = Boolean(input && input.value.trim());
        new FormData(form).forEach(function (value, name) {
            if (typeof value === 'string' && value !== '' && (searching || value !== defaults[name])) {
                params.append(name, value);
            }
        });
        url.search = params.toString();
        return url;
    }

    function report() {
        var query = asked;
        asked = '';
        if (!query || query !== shown || query === reported || !results.querySelector('[data-archive-none]')) {
            return;
        }
        reported = query;
        var url = new URL(form.action, window.location.href);
        url.search = new URLSearchParams({ q: query, find: '1' }).toString();
        fetch(url.toString(), { redirect: 'manual', credentials: 'same-origin' }).catch(function () {});
    }

    function ask() {
        window.clearTimeout(idle);
        asked = input ? input.value.trim() : '';
    }

    function askWhenIdle() {
        window.clearTimeout(idle);
        idle = window.setTimeout(function () {
            ask();
            if (!pending || asked === shown) {
                report();
            }
        }, IDLE);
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

    function sameChoices(select, next) {
        return select.value === next.value && select.options.length === next.options.length
            && Array.prototype.every.call(select.options, function (option, index) {
                return option.value === next.options[index].value && option.text === next.options[index].text;
            });
    }

    function syncSort(nextForm) {
        var select = form.querySelector('select[name="sort"]');
        var next = nextForm && nextForm.querySelector('select[name="sort"]');
        if (!select || !next || sameChoices(select, next)) {
            return;
        }
        select.replaceChildren.apply(select, Array.prototype.map.call(next.options, function (option) {
            return document.importNode(option, true);
        }));
        select.selectedIndex = next.selectedIndex;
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
        var nextForm = doc.querySelector('[data-archive-form]');
        syncHidden(nextForm);
        syncSort(nextForm);
        return true;
    }

    function focusChip(href) {
        var same = Array.prototype.filter.call(results.querySelectorAll('.chips a[href]'), function (chip) {
            return chip.getAttribute('href') === href;
        });
        var target = same[0] || results.querySelector('.chips [aria-current="true"]')
            || results.querySelector('[data-archive-count]');
        target.focus();
    }

    function focusCount() {
        results.scrollIntoView({ block: 'start' });
        results.querySelector('[data-archive-count]').focus({ preventScroll: true });
    }

    function load(url, fallback, after) {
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
                shown = (url.searchParams.get('q') || '').trim();
                window.history.replaceState(window.history.state, '', url.pathname + url.search);
                if (after) {
                    after();
                }
                report();
            })
            .catch(function (error) {
                if (error && error.name === 'AbortError') {
                    return;
                }
                if (pending === controller) {
                    pending = null;
                    asked = '';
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
            window.clearTimeout(idle);
        });
        input.addEventListener('compositionend', function () {
            composing = false;
            later();
            askWhenIdle();
        });
        input.addEventListener('input', function (event) {
            if (composing || event.isComposing) {
                return;
            }
            later();
            askWhenIdle();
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
        ask();
        load(formUrl(), function () {
            form.submit();
        });
    });

    window.addEventListener('pagehide', function () {
        window.clearTimeout(idle);
        asked = '';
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
        var href = link.getAttribute('href');
        var chip = Boolean(link.closest('.chips'));
        load(url, function () {
            window.location.assign(url.toString());
        }, chip ? function () {
            focusChip(href);
        } : focusCount);
    });
}());
