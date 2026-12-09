/* Shared by website and APK (Gradle copies this into assets). */
(function () {
  if (!window.AndroidShell) return;
  document.documentElement.dataset.androidShell = "true";
  if (window.floatShellBack) return;
  function visible(element) {
    var rect = element.getBoundingClientRect();
    var style = getComputedStyle(element);
    return rect.width > 0 && rect.height > 0 && rect.bottom > 0 && rect.right > 0 &&
      rect.top < innerHeight && rect.left < innerWidth && style.visibility !== "hidden" &&
      style.display !== "none" && style.opacity !== "0" &&
      !element.closest("[inert], [aria-hidden='true']");
  }
  function lastVisible(selector, parent) {
    return Array.from((parent || document).querySelectorAll(selector)).filter(visible).pop();
  }
  window.floatShellBack = function () {
    var modal = lastVisible("[data-ui='modal'], .modal-overlay, [role='dialog'][aria-modal='true']");
    if (modal) {
      var close = lastVisible("[data-android-dismiss], [aria-label='关闭'], [aria-label='取消']", modal);
      if (close) close.click();
      else modal.click();
      return true;
    }
    // Icon actions also reuse .page-back-btn; only explicit back semantics are safe.
    var back = lastVisible("[data-android-back], button[aria-label='返回'], button[title='返回']");
    if (back) { back.click(); return true; }
    return !window.dispatchEvent(new Event("float-shell-back", { cancelable: true }));
  };
  // Keep manual update available against an older deployed website.
  var observer = new MutationObserver(function () {
    var screen = document.querySelector('[data-active-app="settings"]');
    if (!screen || !window.AndroidShell.checkForUpdates || screen.querySelector('[data-android-update]')) return;
    var title = screen.querySelector('.page-title');
    var body = screen.querySelector('.page-body');
    if (!body || !title || title.textContent.trim() !== '关于与声明') return;
    var card = document.createElement('div');
    card.className = 'g-card';
    card.dataset.androidUpdate = 'true';
    var label = document.createElement('p');
    label.textContent = '安卓应用 v' + window.AndroidShell.getVersion();
    var button = document.createElement('button');
    button.type = 'button';
    button.className = 'ui-btn ui-btn-primary';
    button.textContent = '检查应用更新';
    button.onclick = function () { window.AndroidShell.checkForUpdates(); };
    card.append(label, button);
    body.prepend(card);
  });
  observer.observe(document.documentElement, { childList: true, subtree: true });
})();
