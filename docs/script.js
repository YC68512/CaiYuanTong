/* ==========================================================================
   财院通 · 静态官网交互
   唯一配置入口：APP_CONFIG。下载地址指向 CNB 制品库的国内直链。
   ========================================================================== */

const APP_CONFIG = {
  version: "0.41.0",
  downloadUrl: "https://maven.cnb.cool/caiyuantong-2026/maven/-/packages/cnb/caiyuantong/0.41.0/CaiYuanTong.apk",
  apkName: "CaiYuanTong-v0.41.0.apk",
  apkSize: "约 8.8 MB",
  sha256: "02e0b2d626e909008c01d8700253e651e24f154ac1a544b850ff42d0ed87b507"
};

(function () {
  "use strict";

  var $ = function (selector, scope) {
    return (scope || document).querySelector(selector);
  };

  var $$ = function (selector, scope) {
    return Array.prototype.slice.call((scope || document).querySelectorAll(selector));
  };

  /* 用唯一配置同步下载链接与页面上的版本信息 */
  function applyConfig() {
    $$("[data-download-link]").forEach(function (link) {
      link.setAttribute("href", APP_CONFIG.downloadUrl);
      link.setAttribute("download", APP_CONFIG.apkName);
    });

    var replacements = {
      version: "v" + APP_CONFIG.version,
      size: APP_CONFIG.apkSize,
      apkName: APP_CONFIG.apkName,
      sha256: APP_CONFIG.sha256
    };

    $$("[data-config]").forEach(function (element) {
      var key = element.getAttribute("data-config");
      if (Object.prototype.hasOwnProperty.call(replacements, key)) {
        element.textContent = replacements[key];
      }
    });
  }

  /* 仅基于 User-Agent 判断微信 / QQ 内置浏览器，不上传任何数据 */
  function revealInAppHints() {
    var ua = navigator.userAgent || "";
    var inAppBrowser = /MicroMessenger/i.test(ua) || /\bQQ\/\d/i.test(ua);
    if (!inAppBrowser) return;

    $$("[data-ua-hint]").forEach(function (hint) {
      hint.hidden = false;
    });
  }

  function initNavigation() {
    var toggle = $(".nav-toggle");
    var nav = $("#primary-nav");
    if (!toggle || !nav) return;

    function setExpanded(expanded) {
      toggle.setAttribute("aria-expanded", String(expanded));
      toggle.setAttribute("aria-label", expanded ? "关闭导航菜单" : "打开导航菜单");
      nav.classList.toggle("is-open", expanded);
    }

    toggle.addEventListener("click", function () {
      setExpanded(toggle.getAttribute("aria-expanded") !== "true");
    });

    nav.addEventListener("click", function (event) {
      var link = event.target.closest("a");
      if (link && nav.classList.contains("is-open")) {
        setExpanded(false);
      }
    });

    document.addEventListener("click", function (event) {
      if (!nav.classList.contains("is-open")) return;
      if (!nav.contains(event.target) && !toggle.contains(event.target)) {
        setExpanded(false);
      }
    });

    document.addEventListener("keydown", function (event) {
      if (event.key === "Escape" && nav.classList.contains("is-open")) {
        setExpanded(false);
        toggle.focus();
      }
    });

    var desktopQuery = window.matchMedia("(min-width: 761px)");
    function handleDesktopChange(event) {
      if (event.matches) setExpanded(false);
    }

    if (typeof desktopQuery.addEventListener === "function") {
      desktopQuery.addEventListener("change", handleDesktopChange);
    } else if (typeof desktopQuery.addListener === "function") {
      desktopQuery.addListener(handleDesktopChange);
    }
  }

  /* 滚动时同步顶部导航高亮与顶栏状态 */
  function initScrollState() {
    var header = $(".site-header");
    var links = $$(".nav-link[data-spy]");
    if (!links.length) return;

    var sections = links
      .map(function (link) {
        return document.getElementById(link.getAttribute("href").slice(1));
      })
      .filter(Boolean);

    var frame = 0;

    function update() {
      frame = 0;

      var scrollY = window.scrollY || window.pageYOffset || 0;
      if (header) {
        header.classList.toggle("is-scrolled", scrollY > 8);
      }

      var headerHeight = header ? header.offsetHeight : 64;
      var probe = headerHeight + Math.min(180, window.innerHeight * 0.3);
      var activeId = "";

      sections.forEach(function (section) {
        var rect = section.getBoundingClientRect();
        if (rect.top <= probe && rect.bottom > probe) {
          activeId = section.id;
        }
      });

      var atBottom =
        window.innerHeight + scrollY >=
        document.documentElement.scrollHeight - 4;
      if (atBottom && sections.length) {
        activeId = sections[sections.length - 1].id;
      }

      links.forEach(function (link) {
        if (link.getAttribute("href") === "#" + activeId) {
          link.setAttribute("aria-current", "true");
        } else {
          link.removeAttribute("aria-current");
        }
      });
    }

    function schedule() {
      if (!frame) frame = window.requestAnimationFrame(update);
    }

    window.addEventListener("scroll", schedule, { passive: true });
    window.addEventListener("resize", schedule);
    window.addEventListener("load", schedule);
    update();
  }

  /* 复制文本：优先 navigator.clipboard，失败时降级到选区复制 */
  function copyText(text) {
    if (
      navigator.clipboard &&
      typeof navigator.clipboard.writeText === "function" &&
      window.isSecureContext
    ) {
      return navigator.clipboard.writeText(text).then(
        function () {
          return true;
        },
        function () {
          return legacyCopy(text);
        }
      );
    }

    return Promise.resolve(legacyCopy(text));
  }

  function legacyCopy(text) {
    try {
      var area = document.createElement("textarea");
      area.value = text;
      area.setAttribute("readonly", "");
      area.style.position = "fixed";
      area.style.top = "0";
      area.style.left = "-9999px";
      area.style.opacity = "0";
      document.body.appendChild(area);
      area.select();
      area.setSelectionRange(0, area.value.length);
      var copied = document.execCommand("copy");
      document.body.removeChild(area);
      return copied;
    } catch (error) {
      return false;
    }
  }

  function initCopyButtons() {
    $$("[data-copy-target]").forEach(function (button) {
      var label = $("[data-copy-text]", button);
      var originalLabel = (
        button.getAttribute("data-copy-label") ||
        (label ? label.textContent : button.textContent) ||
        ""
      ).trim();
      var resetTimer = 0;

      button.addEventListener("click", function () {
        var target = button.getAttribute("data-copy-target");
        var text = "";

        if (target === "page-url") {
          text = window.location.href;
        } else {
          var source = document.getElementById(target);
          text = source ? source.textContent.trim() : "";
        }

        if (!text) return;

        copyText(text).then(function (copied) {
          var silent = button.getAttribute("data-copy-silent") === "true";
          if (!copied && silent) return;

          window.clearTimeout(resetTimer);
          if (label) {
            label.textContent = copied ? "已复制" : "请手动复制";
          }
          button.classList.toggle("is-copied", copied);

          resetTimer = window.setTimeout(function () {
            if (label) label.textContent = originalLabel;
            button.classList.remove("is-copied");
          }, 2000);
        });
      });
    });
  }

  function init() {
    applyConfig();
    revealInAppHints();
    initNavigation();
    initScrollState();
    initCopyButtons();
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();
