/* Next Stop info site: small motion helpers. Everything works without this file. */
(function () {
  var root = document.documentElement;
  root.classList.add("js");
  var reduce = window.matchMedia("(prefers-reduced-motion: reduce)");
  var ease = "cubic-bezier(.2, .8, .2, 1)";

  /* details that open and close smoothly (FAQ, table of contents on small screens) */
  document.querySelectorAll("details.anim").forEach(function (det) {
    var sum = det.querySelector("summary");
    var body = det.querySelector(".det-body");
    if (!sum || !body) return;
    sum.addEventListener("click", function (ev) {
      if (reduce.matches || !body.animate) return;
      ev.preventDefault();
      if (det.dataset.busy) return;
      det.dataset.busy = "1";
      if (det.open) {
        det.classList.add("closing");
        var h = body.offsetHeight;
        var a = body.animate([{ height: h + "px", opacity: 1 }, { height: "0px", opacity: 0 }], { duration: 260, easing: ease });
        a.onfinish = function () { det.open = false; det.classList.remove("closing"); delete det.dataset.busy; };
      } else {
        det.open = true;
        var h2 = body.offsetHeight;
        var b = body.animate([{ height: "0px", opacity: 0 }, { height: h2 + "px", opacity: 1 }], { duration: 320, easing: ease });
        b.onfinish = function () { delete det.dataset.busy; };
      }
    });
  });

  /* table of contents: close it on small screens, mark the section in view, slide the marker */
  var toc = document.querySelector(".toc");
  if (toc) {
    var det = toc.closest("details");
    if (det && window.matchMedia("(max-width: 960px)").matches) det.open = false;
    var links = Array.prototype.slice.call(toc.querySelectorAll("a[href^='#']"));
    var marker = toc.querySelector(".marker");
    var setActive = function (id) {
      links.forEach(function (l) {
        var on = l.getAttribute("href") === "#" + id;
        l.classList.toggle("on", on);
        if (on) {
          l.setAttribute("aria-current", "location");
          if (marker) { marker.style.transform = "translateY(" + l.offsetTop + "px)"; marker.style.height = l.offsetHeight + "px"; marker.style.opacity = "1"; }
        } else l.removeAttribute("aria-current");
      });
    };
    if ("IntersectionObserver" in window) {
      var spy = new IntersectionObserver(function (entries) {
        entries.forEach(function (e) { if (e.isIntersecting) setActive(e.target.id); });
      }, { rootMargin: "-30% 0px -60% 0px" });
      links.forEach(function (l) { var t = document.querySelector(l.getAttribute("href")); if (t) spy.observe(t); });
    }
    if (det) links.forEach(function (l) {
      l.addEventListener("click", function () { if (window.matchMedia("(max-width: 960px)").matches) det.open = false; });
    });
  }

  /* gentle reveal of illustrations and blocks as they scroll into view */
  if (!reduce.matches && "IntersectionObserver" in window) {
    var items = document.querySelectorAll(".stop .vis, .stop .txt, .speed-line li, .terminus, .aboard dl > div, .getit .box, .doc .fig, .doc .tbl, .lvl-scale");
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (e) {
        if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); }
      });
    }, { rootMargin: "0px 0px -8% 0px" });
    items.forEach(function (el, i) {
      if (el.getBoundingClientRect().top < window.innerHeight) return; /* already on screen: leave as is */
      el.classList.add("pre");
      io.observe(el);
    });
  }
})();
