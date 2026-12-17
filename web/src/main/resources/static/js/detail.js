(function () {
    'use strict';

    document.addEventListener('click', function (event) {
        var link = event.target.closest('[data-detail-close]');
        var details = link && link.closest('details');
        if (!details || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) {
            return;
        }
        var summary = details.querySelector('summary');
        event.preventDefault();
        details.open = false;
        summary.focus();
        summary.scrollIntoView({ block: 'nearest' });
    });
})();
