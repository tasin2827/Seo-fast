package com.example.automation

object SeoFastJsScripts {

    /**
     * Spoofs Page Visibility API on ytViewerWebView so YouTube / video players
     * never pause when the screen is off or another WebView tab is focused.
     */
    const val PAGE_VISIBILITY_SPOOF_JS = """
        (function() {
            try {
                Object.defineProperty(document, 'hidden', { get: function() { return false; }, configurable: true });
                Object.defineProperty(document, 'webkitHidden', { get: function() { return false; }, configurable: true });
                Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
                document.hasFocus = function() { return true; };
                if (!window.__sfVisSpoofed) {
                    window.__sfVisSpoofed = true;
                    window.addEventListener('visibilitychange', function(e) { e.stopImmediatePropagation(); }, true);
                    document.addEventListener('visibilitychange', function(e) { e.stopImmediatePropagation(); }, true);
                }
            } catch (e) {}
        })();
    """

    const val SCRAPE_BALANCE_JS = """
        (function() {
            try {
                var priority = document.querySelectorAll('#main_balans, .balans, [class*="balans"], [class*="balance"], a[href*="money"], header b, header span, .topbar b, .user_info b');
                for (var i = 0; i < priority.length; i++) {
                    var t = (priority[i].innerText || '').trim();
                    if (/^\d+(?:[.,]\d+)?\s*(?:руб\.?|₽|RUB)/i.test(t) && t.length <= 24) {
                        return t;
                    }
                }
                return '';
            } catch (e) { return ''; }
        })();
    """

    /**
     * STATE 1 & 2 (Structure-Based Row Finder — NO fragile class names or parent banner wrapper needed):
     * 1) Checks login state & scrapes top-right balance badge.
     * 2) Scans ALL visible compact rows (tr, div, li; height 25px-195px, width > 200px) that match:
     *    - /\bID:\s*\d+/i
     *    - /\b(\d+)\s*(?:сек|sec)\b/i
     *    - Does NOT contain 'Установка приложений', 'Package Install', or '[Задание]'
     *    - Contains no nested matching task rows (prevents matching outer container wrappers)
     * 3) Counts all matching rows (`rowCount`) and clicks ONLY the FIRST row's title link ONCE
     *    (supports both short numeric titles like '2221'/'423' and full text titles).
     */
    const val FIND_AND_CLICK_FIRST_YT_TASK_JS = """
        (function() {
            try {
                var href = (window.location.href || '').toLowerCase();
                var passInput = document.querySelector('input[type="password"]');
                var passVisible = false;
                if (passInput) {
                    var pr = passInput.getBoundingClientRect();
                    var pst = window.getComputedStyle(passInput);
                    passVisible = pr.height > 0 && pr.width > 0 && pst.display !== 'none' && pst.visibility !== 'hidden';
                }

                // Scrape top-right balance badge
                var balance = '';
                var balEls = document.querySelectorAll('#main_balans, .balans, [class*="balans"], [class*="balance"], a[href*="money"], header b, header span, .topbar b, .user_info b');
                for (var b = 0; b < balEls.length; b++) {
                    var bt = (balEls[b].innerText || '').trim();
                    if (/^\d+(?:[.,]\d+)?\s*(?:руб\.?|₽|RUB)/i.test(bt) && bt.length <= 24) {
                        balance = bt;
                        break;
                    }
                }

                var idRegex = /\bID:\s*\d+/i;
                var secRegex = /\b(\d+)\s*(?:сек|sec)\.?\b/i;
                function isExcludedTask(txt) {
                    return /Установка\s+приложений/i.test(txt) ||
                           /Package\s+Install/i.test(txt) ||
                           /\[Задание\]/i.test(txt);
                }

                var allCandidates = document.querySelectorAll('tr, div, li');
                var matchedRows = [];
                for (var i = 0; i < allCandidates.length; i++) {
                    var row = allCandidates[i];
                    var rRect = row.getBoundingClientRect();
                    if (rRect.width < 200 || rRect.height < 25 || rRect.height > 195) continue;

                    var st = window.getComputedStyle(row);
                    if (st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity) === 0) continue;

                    var rowText = (row.innerText || '').trim();
                    if (!rowText || rowText.length > 600) continue;
                    if (isExcludedTask(rowText)) continue;
                    if (!idRegex.test(rowText)) continue;
                    var secMatch = rowText.match(secRegex);
                    if (!secMatch) continue;

                    // Skip outer container wrappers that contain a smaller matching YouTube task row
                    var hasChildMatch = false;
                    var descendants = row.querySelectorAll('tr, div, li');
                    for (var d = 0; d < descendants.length; d++) {
                        var child = descendants[d];
                        var cr = child.getBoundingClientRect();
                        if (cr.width >= 200 && cr.height >= 25 && cr.height <= 195) {
                            var ct = (child.innerText || '').trim();
                            if (ct && !isExcludedTask(ct) && idRegex.test(ct) && secRegex.test(ct)) {
                                hasChildMatch = true;
                                break;
                            }
                        }
                    }
                    if (hasChildMatch) continue;

                    matchedRows.push({ el: row, rect: rRect, seconds: parseInt(secMatch[1], 10) });
                }

                if (matchedRows.length === 0) {
                    if (href.indexOf('login') !== -1 || href.indexOf('auth') !== -1 || passVisible) {
                        return JSON.stringify({ status: 'login', rowCount: 0, balance: balance });
                    }
                    return JSON.stringify({
                        status: document.readyState === 'complete' ? 'empty' : 'loading',
                        rowCount: 0,
                        balance: balance
                    });
                }

                var first = matchedRows[0];
                var firstRow = first.el;
                var firstRect = first.rect;
                var seconds = isNaN(first.seconds) || first.seconds <= 0 ? 20 : first.seconds;

                // Pick clickable title link on the left/main column (allows numeric titles like '2221', '423')
                var links = firstRow.querySelectorAll('a, span[onclick], div[onclick], [role="button"]');
                var chosenLink = null;
                for (var k = 0; k < links.length; k++) {
                    var lk = links[k];
                    var lr = lk.getBoundingClientRect();
                    if (lr.width <= 4 || lr.height <= 4) continue;
                    var lText = (lk.innerText || '').trim();
                    var onclk = (lk.getAttribute('onclick') || '').toLowerCase();
                    var lhref = (lk.getAttribute('href') || '').toLowerCase();
                    if (!lText) continue;
                    if (/^(жалоб|скрыть|report|hide|vip|premium|new|\?|!|x)$/i.test(lText)) continue;
                    if (/^\[\d+\]$/.test(lText) || /\bID:\s*\d+/i.test(lText)) continue;
                    if (/балл|бонус|руб\.?|сек\.?/i.test(lText) && lText.length < 28) continue;
                    if (onclk.indexOf('zhalob') !== -1 || onclk.indexOf('hide') !== -1 || lhref.indexOf('zhalob') !== -1) continue;
                    // Ignore tiny right-side counters/icons when left-side title links exist
                    if (lr.left > firstRect.left + firstRect.width * 0.72 && chosenLink !== null) continue;
                    chosenLink = lk;
                    break;
                }

                // Fallback: if no dedicated link tag matched, click left-most text link
                if (!chosenLink && links.length > 0) {
                    for (var m = 0; m < links.length; m++) {
                        var fb = links[m];
                        var fr = fb.getBoundingClientRect();
                        if (fr.width > 6 && fr.height > 6 && fr.left < firstRect.left + firstRect.width * 0.65) {
                            chosenLink = fb;
                            break;
                        }
                    }
                }

                if (chosenLink) {
                    var title = (chosenLink.innerText || '').trim();
                    chosenLink.scrollIntoView({ block: 'center', behavior: 'instant' });
                    var tr = chosenLink.getBoundingClientRect();
                    chosenLink.click();
                    return JSON.stringify({
                        status: 'clicked',
                        rowCount: matchedRows.length,
                        seconds: seconds,
                        title: title.substring(0, 80),
                        balance: balance,
                        cx: tr.left + tr.width / 2.0,
                        cy: tr.top + tr.height / 2.0
                    });
                }

                return JSON.stringify({
                    status: 'empty',
                    rowCount: matchedRows.length,
                    balance: balance
                });
            } catch (err) {
                return JSON.stringify({ status: 'error', message: String(err), rowCount: 0 });
            }
        })();
    """

    /**
     * STATE 3: Ultra-fast detection & synchronous click of the moving purple/magenta circle
     * inside the inline 'Кликните по кружочку...' box.
     * Clicks synchronously inside the SAME JS call AND returns rect center (cx, cy)
     * for instant native MotionEvent retry/fallback while the circle is moving.
     */
    const val DETECT_AND_CLICK_CIRCLE_JS = """
        (function(shouldClick) {
            try {
                // Locate the deepest/smallest element containing the 'Кликните по кружочку...' magenta bar
                var barEl = null;
                var bestArea = 1e12;
                var all = document.querySelectorAll('div, span, p, td, b, strong');
                for (var i = 0; i < all.length; i++) {
                    var el = all[i];
                    var txt = (el.innerText || '').trim();
                    if (txt.length > 0 && txt.length < 140 && (/кружоч/i.test(txt) || /click\s+the\s+circle/i.test(txt))) {
                        var rect = el.getBoundingClientRect();
                        var area = rect.width * rect.height;
                        if (rect.width > 40 && rect.height > 12 && area < bestArea) {
                            bestArea = area;
                            barEl = el;
                        }
                    }
                }

                // Fallback: look for magenta header bar if text node is split
                if (!barEl) {
                    for (var j = 0; j < all.length; j++) {
                        var st = window.getComputedStyle(all[j]);
                        var bg = st.backgroundColor || '';
                        if (bg.indexOf('rgb(') !== -1) {
                            var nums = bg.match(/\d+/g);
                            if (nums && nums.length >= 3) {
                                var r = parseInt(nums[0], 10), g = parseInt(nums[1], 10), b = parseInt(nums[2], 10);
                                if (r > 130 && b > 100 && g < 90 && all[j].getBoundingClientRect().width > 100) {
                                    barEl = all[j];
                                    break;
                                }
                            }
                        }
                    }
                }

                if (!barEl) return JSON.stringify({ found: false });

                // Promote narrow centered text span/bold tag up to the full magenta header bar
                for (var up = 0; up < 3 && barEl.parentElement; up++) {
                    var p = barEl.parentElement;
                    var pTxt = (p.innerText || '').trim();
                    var pRect = p.getBoundingClientRect();
                    var bRectNow = barEl.getBoundingClientRect();
                    if (pTxt.length < 140 && pRect.height <= 56 && pRect.width >= bRectNow.width) {
                        var pBg = window.getComputedStyle(p).backgroundColor || '';
                        var isInline = /^(SPAN|B|STRONG|P|FONT)$/i.test(barEl.tagName);
                        if (isInline || pBg.indexOf('rgb(') !== -1) {
                            barEl = p;
                        } else {
                            break;
                        }
                    } else {
                        break;
                    }
                }

                var barRect = barEl.getBoundingClientRect();
                var box = barEl.parentElement || barEl;
                if (box.getBoundingClientRect().height < barRect.height + 24 && box.parentElement) {
                    box = box.parentElement;
                }
                var items = box.querySelectorAll('a, div, span, img, svg, canvas, button, input[type="button"], input[type="image"]');
                var best = null;
                var bestScore = -1;

                for (var k = 0; k < items.length; k++) {
                    var c = items[k];
                    if (c === barEl || c.contains(barEl)) continue;
                    var cr = c.getBoundingClientRect();
                    if (cr.width < 12 || cr.width > 60 || cr.height < 12 || cr.height > 60) continue;
                    if (Math.abs(cr.width - cr.height) > 12) continue;
                    // Must sit horizontally within the verification box and below the magenta header
                    if (cr.left < barRect.left - 12 || cr.right > barRect.right + 12) continue;
                    if (cr.top < barRect.bottom - 6 || cr.bottom > barRect.bottom + 150) continue;

                    var cst = window.getComputedStyle(c);
                    if (cst.display === 'none' || cst.visibility === 'hidden' || parseFloat(cst.opacity) === 0) continue;

                    var br = cst.borderRadius || '';
                    var bgc = cst.backgroundColor || '';
                    var tag = c.tagName.toLowerCase();
                    var hasAction = c.hasAttribute('onclick') || c.hasAttribute('href') || tag === 'a' || tag === 'button' || cst.cursor === 'pointer';

                    var score = 0;
                    if (br.indexOf('%') !== -1 || (parseFloat(br) >= cr.width * 0.35)) score += 3;
                    if (tag === 'svg' || tag === 'img') score += 2;
                    if (hasAction) score += 2;
                    if (bgc.indexOf('rgb') !== -1 && bgc !== 'rgba(0, 0, 0, 0)') {
                        score += 2;
                        var cNums = bgc.match(/\d+/g);
                        if (cNums && cNums.length >= 3) {
                            var crCol = parseInt(cNums[0], 10), cgCol = parseInt(cNums[1], 10), cbCol = parseInt(cNums[2], 10);
                            if (crCol > 100 && cbCol > 100 && cgCol < 110) score += 6; // Purple/magenta circle boost
                        }
                    }

                    if (score > bestScore) {
                        bestScore = score;
                        best = c;
                    }
                }

                if (!best) return JSON.stringify({ found: false });

                var brRect = best.getBoundingClientRect();
                var cx = brRect.left + brRect.width / 2.0;
                var cy = brRect.top + brRect.height / 2.0;

                if (shouldClick) {
                    var clickTarget = best.closest('a, button, [onclick]') || best;
                    if (typeof clickTarget.click === 'function') {
                        clickTarget.click();
                    } else {
                        clickTarget.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window }));
                    }
                }

                return JSON.stringify({
                    found: true,
                    clicked: !!shouldClick,
                    cx: cx,
                    cy: cy
                });
            } catch (e) {
                return JSON.stringify({ found: false, error: String(e) });
            }
        })
    """

    /**
     * STATE 4 (Tab 2): Click Video Play Button (handles direct <video> OR cross-origin YouTube <iframe> center).
     */
    const val PLAY_VIDEO_OR_LOCATE_IFRAME_JS = """
        (function() {
            try {
                var v = document.querySelector('video');
                if (v) {
                    if (!v.paused && v.currentTime > 0) {
                        return JSON.stringify({ status: 'playing' });
                    }
                    try {
                        v.muted = true;
                        var p = v.play();
                        if (p && p.catch) p.catch(function(){});
                        return JSON.stringify({ status: 'played_video' });
                    } catch (err) {}
                }

                // Cross-origin YouTube / embed iframe (e.g. fru.blogspot.com)
                var iframes = document.querySelectorAll('iframe');
                var bestIframe = null;
                var bestArea = 0;
                for (var i = 0; i < iframes.length; i++) {
                    var fr = iframes[i];
                    var src = (fr.getAttribute('src') || '').toLowerCase();
                    var rect = fr.getBoundingClientRect();
                    if (rect.width < 180 || rect.height < 120) continue;
                    var area = rect.width * rect.height;
                    if (src.indexOf('youtube') !== -1 || src.indexOf('youtu.be') !== -1 || src.indexOf('player') !== -1 || area > bestArea) {
                        bestArea = area;
                        bestIframe = fr;
                        if (src.indexOf('youtube') !== -1 || src.indexOf('youtu.be') !== -1) break;
                    }
                }

                if (bestIframe) {
                    var ir = bestIframe.getBoundingClientRect();
                    return JSON.stringify({
                        status: 'tap_iframe',
                        cx: ir.left + ir.width / 2.0,
                        cy: ir.top + ir.height / 2.0
                    });
                }

                // Fallback play button icon
                var playBtns = document.querySelectorAll('.ytp-large-play-button, button[aria-label*="Play"], [class*="play"]');
                for (var k = 0; k < playBtns.length; k++) {
                    var pb = playBtns[k];
                    var pr = pb.getBoundingClientRect();
                    if (pr.width > 16 && pr.height > 16) {
                        pb.click();
                        return JSON.stringify({ status: 'tap_iframe', cx: pr.left + pr.width / 2.0, cy: pr.top + pr.height / 2.0 });
                    }
                }

                return JSON.stringify({ status: 'waiting_player' });
            } catch (e) {
                return JSON.stringify({ status: 'error', message: String(e) });
            }
        })();
    """

    /**
     * STATE 4 Ad Skipper: detects YouTube player skip button via getBoundingClientRect() (never offsetParent!),
     * strictly BELOW 115px so it NEVER clicks SEO-FAST's own top-right 'Пропустить' (skip task) button!
     */
    const val AD_SKIPPER_JS = """
        (function() {
            try {
                var selectors = '.ytp-skip-ad-button, .ytp-ad-skip-button, .ytp-ad-skip-button-modern';
                var list = document.querySelectorAll(selectors);
                for (var i = 0; i < list.length; i++) {
                    var el = list[i];
                    var r = el.getBoundingClientRect();
                    if (r.width > 10 && r.height > 10 && r.top >= 115) {
                        el.click();
                        return JSON.stringify({ skipped: true, cx: r.left + r.width / 2.0, cy: r.top + r.height / 2.0 });
                    }
                }
                var btns = document.querySelectorAll('button, a, div[role="button"]');
                for (var j = 0; j < btns.length; j++) {
                    var b = btns[j];
                    var br = b.getBoundingClientRect();
                    if (br.width <= 10 || br.height <= 10 || br.top < 115) continue;
                    var txt = (b.innerText || '').trim();
                    if (/^(skip|skip ad|skip ads|пропустить)$/i.test(txt)) {
                        b.click();
                        return JSON.stringify({ skipped: true, cx: br.left + br.width / 2.0, cy: br.top + br.height / 2.0 });
                    }
                }
                return JSON.stringify({ skipped: false });
            } catch (e) {
                return JSON.stringify({ skipped: false });
            }
        })();
    """

    /**
     * STATE 5 (Tab 2): Look in top header area (0px-130px) ONLY for 'Смотреть следующее видео'
     * and click ONCE ONLY (never double-click to avoid 'Ошибка запроса').
     */
    const val CLICK_TOP_NEXT_VIDEO_BAR_JS = """
        (function() {
            try {
                var bodyTxt = (document.body ? document.body.innerText : '') || '';
                var errorShown = /Ошибка\s+запроса/i.test(bodyTxt);
                if (errorShown) {
                    return JSON.stringify({ clicked: false, waiting: false, errorShown: true });
                }

                var candidates = document.querySelectorAll('a, button, div, span, input[type="button"], input[type="submit"]');
                var best = null;

                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
                    var rect = el.getBoundingClientRect();
                    if (rect.width < 40 || rect.height < 16) continue;
                    if (rect.top < 0 || rect.top > 130) continue;

                    var txt = (el.innerText || el.value || '').trim();
                    if (!txt) continue;

                    if (/Смотреть\s+следующее\s+видео/i.test(txt) || /следующее\s+видео/i.test(txt) || /Подтвердить\s+просмотр/i.test(txt)) {
                        best = el;
                        if (el.tagName === 'A' || el.tagName === 'BUTTON' || el.hasAttribute('onclick')) break;
                    }
                }

                if (best) {
                    var r = best.getBoundingClientRect();
                    var confirmTarget = best.closest('a, button, [onclick]') || best;
                    if (typeof confirmTarget.click === 'function') {
                        confirmTarget.click();
                    } else {
                        confirmTarget.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window }));
                    }
                    return JSON.stringify({
                        clicked: true,
                        cx: r.left + r.width / 2.0,
                        cy: r.top + r.height / 2.0,
                        errorShown: false
                    });
                }

                // Check if top bar still shows countdown seconds
                var topTimer = false;
                for (var j = 0; j < candidates.length; j++) {
                    var tr = candidates[j].getBoundingClientRect();
                    if (tr.top >= 0 && tr.top <= 130 && tr.width > 10 && tr.height > 10) {
                        var ttxt = (candidates[j].innerText || '').trim();
                        if (/^\d{1,3}$/.test(ttxt) || /осталось|wait|секунд|ждите/i.test(ttxt)) {
                            topTimer = true;
                            break;
                        }
                    }
                }

                return JSON.stringify({
                    clicked: false,
                    waiting: topTimer,
                    errorShown: false
                });
            } catch (e) {
                return JSON.stringify({ clicked: false, error: String(e) });
            }
        })();
    """

    /**
     * Universal Captcha Detector:
     * Detects visible reCAPTCHA, hCaptcha, Cloudflare Turnstile/Challenge, Yandex SmartCaptcha,
     * or image/math captcha prompts — EXPLICITLY EXCLUDING SEO-FAST's moving purple circle ('кружоч').
     */
    const val UNIVERSAL_CAPTCHA_DETECTOR_JS = """
        (function() {
            try {
                function isVisible(el) {
                    if (!el) return false;
                    var r = el.getBoundingClientRect();
                    if (r.width < 12 || r.height < 12) return false;
                    var st = window.getComputedStyle(el);
                    return st.display !== 'none' && st.visibility !== 'hidden' && parseFloat(st.opacity) > 0.05;
                }

                var selectors = [
                    'iframe[src*="recaptcha"]',
                    '.g-recaptcha',
                    'iframe[src*="hcaptcha"]',
                    '.h-captcha',
                    'iframe[src*="challenges.cloudflare.com"]',
                    '.cf-turnstile',
                    '#cf-challenge-running',
                    'iframe[src*="smartcaptcha"]',
                    '.SmartCaptcha-Overlay',
                    'img[src*="captcha"]'
                ];

                for (var i = 0; i < selectors.length; i++) {
                    var els = document.querySelectorAll(selectors[i]);
                    for (var j = 0; j < els.length; j++) {
                        if (isVisible(els[j])) {
                            return JSON.stringify({ detected: true, kind: selectors[i] });
                        }
                    }
                }

                var bodyText = (document.body ? document.body.innerText : '') || '';
                if (/кружоч/i.test(bodyText)) {
                    return JSON.stringify({ detected: false });
                }

                if (/checking\s+your\s+browser|verify\s+you\s+are\s+human|я\s+не\s+робот|введите\s+капчу|подтвердите,\s+что\s+вы\s+не\s+робот/i.test(bodyText)) {
                    var title = (document.title || '').toLowerCase();
                    if (title.indexOf('just a moment') !== -1 || title.indexOf('attention required') !== -1 || bodyText.length < 2500) {
                        return JSON.stringify({ detected: true, kind: 'text_challenge' });
                    }
                }

                return JSON.stringify({ detected: false });
            } catch (e) {
                return JSON.stringify({ detected: false });
            }
        })();
    """
}
