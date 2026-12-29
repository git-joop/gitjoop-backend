(function () {
    'use strict';

    var LIMIT = 1000;
    var form = document.querySelector('[data-contact-form]');
    if (!form) {
        return;
    }
    var content = form.querySelector('textarea[name="content"]');
    var count = form.querySelector('[data-contact-count]');
    var kinds = form.querySelectorAll('input[name="kind"]');

    function showPlaceholder() {
        var chosen = form.querySelector('input[name="kind"]:checked');
        if (chosen) {
            content.placeholder = chosen.getAttribute('data-placeholder');
        }
    }

    function showCount() {
        var length = content.value.length;
        count.textContent = length.toLocaleString('en-US') + ' / ' + LIMIT.toLocaleString('en-US');
        count.classList.toggle('contact-form__count--over', length > LIMIT);
    }

    function show() {
        showPlaceholder();
        showCount();
    }

    kinds.forEach(function (kind) {
        kind.addEventListener('change', showPlaceholder);
    });
    content.addEventListener('input', showCount);
    window.addEventListener('pageshow', show);
    show();
}());
