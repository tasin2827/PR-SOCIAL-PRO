package com.example.automation

object FamsUpJsScripts {

    val INSPECT_FAMSUP_PAGE = """
        (function() {
            var url = window.location.href || '';
            var path = window.location.pathname || '';
            var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
            var lower = bodyText.toLowerCase();

            var isLogin = path.indexOf('/login') !== -1 ||
                path.indexOf('/signin') !== -1 ||
                path.indexOf('/auth') !== -1 ||
                !!document.querySelector('input[type="password"]') ||
                (lower.indexOf('sign in') !== -1 && lower.indexOf('dashboard') === -1 && lower.indexOf('tasks') === -1);

            var isOnTasks = path.indexOf('/tasks') !== -1 || lower.indexOf('available tasks') !== -1;

            var balance = '';
            var moneyMatch = bodyText.match(/(?:Balance|₦|\$)\s*([0-9,]+\.[0-9]+|[0-9]+)/i);
            if (moneyMatch) {
                balance = moneyMatch[1];
            }

            var modalState = 'none';
            var startBtn = null;

            var buttons = document.querySelectorAll('button, a, [role="button"]');
            for (var i = 0; i < buttons.length; i++) {
                var btn = buttons[i];
                var txt = (btn.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt === 'start task' || txt === 'start' || txt === 'view task') {
                    startBtn = btn;
                    modalState = 'start_ready';
                    break;
                }
                if (txt === 'submit proof' || txt === 'confirm task' || txt === 'verify task') {
                    modalState = 'verify_ready';
                    break;
                }
                if (txt === 'task in progress' || txt.indexOf('in progress') !== -1) {
                    modalState = 'in_progress';
                    break;
                }
            }

            var availableTaskCards = [];
            var taskCards = document.querySelectorAll('div, article, section');
            for (var j = 0; j < taskCards.length; j++) {
                var card = taskCards[j];
                var ct = (card.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if ((ct.indexOf('follow a page') !== -1 || ct.indexOf('subscribe') !== -1 || ct.indexOf('task') !== -1) &&
                    (ct.indexOf('earn') !== -1 || ct.indexOf('slots left') !== -1)) {
                    availableTaskCards.push(ct);
                }
            }

            return JSON.stringify({
                url: url,
                isLogin: isLogin,
                isOnTasks: isOnTasks,
                balance: balance,
                modalState: modalState,
                taskCount: availableTaskCards.length
            });
        })();
    """.trimIndent()

    val CLICK_FAMSUP_START_TASK = """
        (function() {
            var buttons = document.querySelectorAll('button, a, [role="button"]');
            for (var i = 0; i < buttons.length; i++) {
                var btn = buttons[i];
                var txt = (btn.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt === 'start task' || txt === 'start' || txt === 'view task') {
                    btn.click();
                    return 'clicked_start';
                }
            }
            return 'not_found';
        })();
    """.trimIndent()

    val CLICK_FAMSUP_VERIFY_OR_CONTINUE = """
        (function() {
            var buttons = document.querySelectorAll('button, a, [role="button"]');
            for (var i = 0; i < buttons.length; i++) {
                var btn = buttons[i];
                var txt = (btn.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt === 'submit proof' || txt === 'confirm task' || txt === 'verify task' || txt === 'continue') {
                    btn.click();
                    return 'clicked_verify';
                }
            }
            return 'not_found';
        })();
    """.trimIndent()
}
