/* Kryon — ratings & reviews UI (shared via /api/reviews, local fallback) */
(function () {
  "use strict";

  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };

  var STAR_PATH = "M12 2.4l2.92 5.92 6.53.95-4.72 4.6 1.11 6.5L12 17.3l-5.84 3.07 1.11-6.5-4.72-4.6 6.53-.95L12 2.4z";
  var RATING_LABELS = {
    1: "1 / 5 · Needs work",
    2: "2 / 5 · Fair",
    3: "3 / 5 · Good",
    4: "4 / 5 · Great",
    5: "5 / 5 · Love it!"
  };

  var API_BASE = /(^|\.)github\.io$/i.test(window.location.hostname)
    ? "https://kryonlauncher.pages.dev"
    : "";
  var localKey = "kryon:reviews:local";
  var deviceKey = "kryon:device";
  var ratedKey = "kryon:rated";
  var myReviewKey = "kryon:my-review";
  var allReviews = [];
  var serverSummary = null;
  var filterState = { category: "All", star: 0, search: "", sort: "newest" };

  var getDeviceId = function () {
    try {
      var id = localStorage.getItem(deviceKey);
      if (!id) {
        id = (crypto.randomUUID ? crypto.randomUUID() : "device-" + Date.now() + "-" + Math.random().toString(36).slice(2));
        localStorage.setItem(deviceKey, id);
      }
      return id;
    } catch (e) {
      return "device-" + Date.now();
    }
  };

  var localReviews = function () {
    try {
      var raw = JSON.parse(localStorage.getItem(localKey) || "[]");
      return Array.isArray(raw) ? raw : [];
    } catch (e) { return []; }
  };

  var getSavedMyReview = function () {
    try {
      var raw = JSON.parse(localStorage.getItem(myReviewKey) || "null");
      if (raw && raw.rating) return raw;
      var dev = getDeviceId();
      return localReviews().find(function (r) { return r.device === dev; }) || null;
    } catch (e) { return null; }
  };

  var saveMyReview = function (entry) {
    try {
      if (entry) localStorage.setItem(myReviewKey, JSON.stringify(entry));
    } catch (e) {}
  };

  var isDeviceRated = function () {
    try {
      if (localStorage.getItem(ratedKey) === "1") return true;
      var dev = getDeviceId();
      return localReviews().some(function (r) { return r.device === dev; });
    } catch (e) { return false; }
  };

  var markDeviceRated = function () {
    try { localStorage.setItem(ratedKey, "1"); } catch (e) {}
  };

  var makeStarSvg = function (size, filled) {
    var svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    svg.setAttribute("viewBox", "0 0 24 24");
    svg.setAttribute("width", String(size));
    svg.setAttribute("height", String(size));
    svg.setAttribute("fill", "currentColor");
    svg.setAttribute("aria-hidden", "true");
    if (filled) svg.setAttribute("class", "is-filled");
    var path = document.createElementNS("http://www.w3.org/2000/svg", "path");
    path.setAttribute("d", STAR_PATH);
    svg.appendChild(path);
    return svg;
  };

  var renderStarRow = function (container, score, size) {
    if (!container) return;
    container.innerHTML = "";
    var rounded = Math.round(Number(score) || 0);
    for (var i = 1; i <= 5; i++) {
      container.appendChild(makeStarSvg(size || 15, i <= rounded));
    }
  };

  var computeSummary = function (reviews) {
    var dist = [0, 0, 0, 0, 0];
    var total = 0;
    reviews.forEach(function (r) {
      var s = Math.min(5, Math.max(1, Math.round(Number(r.rating) || 5)));
      dist[s - 1] += 1;
      total += s;
    });
    var count = reviews.length;
    return {
      count: count,
      average: count ? Math.round((total / count) * 10) / 10 : 0,
      distribution: dist
    };
  };

  /* ---------- Lightbox for review screenshots ---------- */
  var lightbox = null;
  var lightboxImg = null;
  var openLightbox = function (src, alt) {
    if (!lightbox) {
      lightbox = document.createElement("div");
      lightbox.className = "lightbox";
      lightbox.hidden = true;
      lightbox.setAttribute("role", "dialog");
      lightbox.setAttribute("aria-modal", "true");
      lightbox.setAttribute("aria-label", "Screenshot preview");

      var closeBtn = document.createElement("button");
      closeBtn.type = "button";
      closeBtn.className = "lightbox-close";
      closeBtn.setAttribute("aria-label", "Close preview");
      closeBtn.textContent = "×";
      closeBtn.addEventListener("click", function () { lightbox.hidden = true; });

      lightboxImg = document.createElement("img");
      lightbox.appendChild(closeBtn);
      lightbox.appendChild(lightboxImg);
      lightbox.addEventListener("click", function (e) {
        if (e.target === lightbox) lightbox.hidden = true;
      });
      document.addEventListener("keydown", function (e) {
        if (e.key === "Escape" && lightbox && !lightbox.hidden) lightbox.hidden = true;
      });
      document.body.appendChild(lightbox);
    }
    lightboxImg.src = src;
    lightboxImg.alt = alt || "Screenshot attached to review";
    lightbox.hidden = false;
  };

  var imageSrc = function (id) {
    return String(id).indexOf("data:") === 0 ? id : API_BASE + "/api/review-image?id=" + encodeURIComponent(id);
  };

  var buildReviewCard = function (r) {
    var rating = Math.min(5, Math.max(1, Math.round(Number(r.rating) || 5)));
    var item = document.createElement("article");
    item.className = "review-item";

    var head = document.createElement("div");
    head.className = "review-item-head";
    var avatar = document.createElement("span");
    avatar.className = "review-avatar";
    avatar.textContent = (r.name || "A").charAt(0).toUpperCase();

    var who = document.createElement("span");
    who.className = "review-item-who";
    var name = document.createElement("span");
    name.className = "review-item-name";
    name.textContent = r.name || "Anonymous";
    var date = document.createElement("span");
    date.className = "review-item-date";
    var d = new Date(r.date);
    date.textContent = isNaN(d.getTime()) ? "" : d.toLocaleDateString();
    who.appendChild(name);
    who.appendChild(date);

    var stars = document.createElement("span");
    stars.className = "review-item-stars";
    stars.setAttribute("aria-label", rating + " out of 5 stars");
    renderStarRow(stars, rating, 13);

    head.appendChild(avatar);
    head.appendChild(who);
    head.appendChild(stars);

    var badges = document.createElement("div");
    badges.className = "review-item-badges";
    var cat = document.createElement("span");
    cat.className = "review-item-cat";
    cat.textContent = r.category || "Feedback";
    var scorePill = document.createElement("span");
    scorePill.className = "review-item-score";
    scorePill.textContent = rating + ".0 ★";
    badges.appendChild(cat);
    badges.appendChild(scorePill);

    item.appendChild(head);
    item.appendChild(badges);
    if (r.text) {
      var body = document.createElement("p");
      body.className = "review-item-text";
      body.textContent = r.text;
      item.appendChild(body);
    }
    if (r.reply) {
      var replyBox = document.createElement("div");
      replyBox.className = "review-dev-reply";
      var replyHead = document.createElement("div");
      replyHead.className = "review-dev-reply-head";
      var replyAuthor = document.createElement("span");
      replyAuthor.className = "review-dev-badge mono";
      replyAuthor.textContent = "NawzBlaze · Developer";
      replyHead.appendChild(replyAuthor);
      if (r.repliedAt) {
        var rd = new Date(r.repliedAt);
        if (!isNaN(rd.getTime())) {
          var replyDate = document.createElement("span");
          replyDate.className = "review-item-date";
          replyDate.textContent = rd.toLocaleDateString();
          replyHead.appendChild(replyDate);
        }
      }
      var replyText = document.createElement("p");
      replyText.className = "review-dev-reply-text";
      replyText.textContent = r.reply;
      replyBox.appendChild(replyHead);
      replyBox.appendChild(replyText);
      item.appendChild(replyBox);
    }

    var images = r.images || [];
    if (images.length) {
      var gallery = document.createElement("div");
      gallery.className = "review-item-images";
      images.forEach(function (id) {
        var btn = document.createElement("button");
        btn.type = "button";
        btn.setAttribute("aria-label", "View attached screenshot");
        var src = imageSrc(id);
        btn.addEventListener("click", function () { openLightbox(src, "Screenshot attached to review"); });
        var img = document.createElement("img");
        img.src = src;
        img.alt = "Screenshot attached to review";
        img.loading = "lazy";
        btn.appendChild(img);
        gallery.appendChild(btn);
      });
      item.appendChild(gallery);
    }
    return item;
  };

  /* ---------- Render user's own submitted review ---------- */
  var renderMyReview = function (mine) {
    var wrap = $("#my-review-wrap");
    if (!wrap) return;
    if (!mine) {
      wrap.hidden = true;
      wrap.innerHTML = "";
      return;
    }
    wrap.innerHTML = "";
    var box = document.createElement("div");
    box.className = "my-review-card";
    var kicker = document.createElement("span");
    kicker.className = "my-review-kicker";
    kicker.textContent = mine.status === "rejected"
      ? "Your submitted rating & review · Hidden by moderator"
      : "Your submitted rating & review · Published";
    box.appendChild(kicker);
    box.appendChild(buildReviewCard(mine));
    wrap.appendChild(box);
    wrap.hidden = false;
  };

  /* ---------- Summary & hero badge rendering ---------- */
  var renderSummary = function (reviews) {
    var s = serverSummary || computeSummary(reviews);
    var avgEl = $("#summary-avg");
    var starsEl = $("#summary-stars");
    var countEl = $("#summary-count");

    if (avgEl) avgEl.textContent = s.count ? s.average.toFixed(1) : "0.0";
    if (starsEl) renderStarRow(starsEl, s.average, 16);
    if (countEl) {
      countEl.textContent = s.count
        ? s.count + (s.count === 1 ? " rating" : " ratings")
        : "0 ratings — be the first";
    }

    var heroScore = $("#hero-rating-score");
    var heroCount = $("#hero-rating-count");
    if (heroScore && heroCount) {
      heroScore.textContent = s.count ? s.average.toFixed(1) + " / 5" : "0.0";
      heroCount.textContent = s.count
        ? s.count + (s.count === 1 ? " rating · View reviews" : " ratings · View reviews")
        : "0 ratings · Rate Kryon";
    }

    var barsWrap = $("#rating-bars");
    if (barsWrap) {
      $$(".rating-bar-row", barsWrap).forEach(function (row) {
        var star = parseInt(row.getAttribute("data-star"), 10);
        var c = s.distribution[star - 1] || 0;
        var pct = s.count ? Math.round((c / s.count) * 100) : 0;
        var fill = $(".rating-bar-fill", row);
        var num = $(".rating-bar-count", row);
        if (fill) fill.style.width = pct + "%";
        if (num) num.textContent = String(c);
        row.classList.toggle("is-active", filterState.star === star);
      });
    }
  };

  /* ---------- Reviews list rendering ---------- */
  var applyFiltersAndSort = function (reviews) {
    var list = reviews.filter(function (r) {
      var rating = Math.min(5, Math.max(1, Math.round(Number(r.rating) || 5)));
      if (filterState.category !== "All" && (r.category || "Feedback") !== filterState.category) return false;
      if (filterState.star > 0 && rating !== filterState.star) return false;
      if (filterState.search) {
        var q = filterState.search.toLowerCase();
        var hay = ((r.name || "") + " " + (r.text || "") + " " + (r.category || "")).toLowerCase();
        if (hay.indexOf(q) === -1) return false;
      }
      return true;
    });

    if (filterState.sort === "highest") {
      list.sort(function (a, b) { return (Number(b.rating) || 5) - (Number(a.rating) || 5); });
    } else if (filterState.sort === "lowest") {
      list.sort(function (a, b) { return (Number(a.rating) || 5) - (Number(b.rating) || 5); });
    } else {
      list.sort(function (a, b) { return new Date(b.date || 0) - new Date(a.date || 0); });
    }
    return list;
  };

  var renderReviews = function (reviews) {
    allReviews = Array.isArray(reviews) ? reviews.slice() : [];
    renderSummary(allReviews);

    var list = $("#review-list");
    if (!list) return;
    list.innerHTML = "";

    var limit = parseInt(list.getAttribute("data-limit"), 10);
    var filtered = isNaN(limit) ? applyFiltersAndSort(allReviews) : allReviews;
    var showingEl = $("#reviews-showing");
    if (showingEl) {
      showingEl.textContent = "Showing " + filtered.length + " of " + allReviews.length + (allReviews.length === 1 ? " review" : " reviews");
    }

    var toShow = !isNaN(limit) && limit > 0 ? filtered.slice(0, limit) : filtered;
    if (!toShow.length) {
      var empty = document.createElement("p");
      empty.className = "review-empty";
      empty.textContent = allReviews.length
        ? "No reviews match your current filters."
        : "No reviews yet — be the first to rate and share one.";
      list.appendChild(empty);
      return;
    }

    toShow.forEach(function (r) {
      list.appendChild(buildReviewCard(r));
    });
  };

  var lockForm = function (msg, mine) {
    var form = $("#review-form");
    if (!form) return;
    form.classList.add("is-locked");
    $$("input, textarea, button", form).forEach(function (el) {
      el.disabled = true;
    });
    var existing = $(".review-locked-banner", form);
    if (!existing) {
      var banner = document.createElement("div");
      banner.className = "review-locked-banner";
      banner.setAttribute("role", "status");
      banner.textContent = msg || "✓ You have already rated Kryon Launcher from this device. One rating per device is allowed.";
      form.insertBefore(banner, form.firstChild);
    }
    if (mine) {
      renderMyReview(mine);
      if (!$("#my-review-wrap") && !$(".my-review-inline", form)) {
        var inline = document.createElement("div");
        inline.className = "my-review-inline";
        inline.style.marginBottom = "16px";
        inline.appendChild(buildReviewCard(mine));
        form.insertBefore(inline, form.children[1] || null);
      }
    }
  };

  /* ---------- Load initial data ---------- */
  fetch(API_BASE + "/api/reviews?deviceId=" + encodeURIComponent(getDeviceId()), { headers: { Accept: "application/json" } })
    .then(function (r) { return r.ok ? r.json() : null; })
    .then(function (data) {
      if (data && typeof data.count === "number") {
        serverSummary = {
          count: data.count,
          average: Number(data.average) || 0,
          distribution: Array.isArray(data.distribution) ? data.distribution : [0, 0, 0, 0, 0]
        };
      }
      var list = data && Array.isArray(data.reviews) ? data.reviews : localReviews();
      var mine = (data && data.myReview) || getSavedMyReview();
      if (mine) saveMyReview(mine);
      if ((data && data.hasRated) || isDeviceRated()) {
        markDeviceRated();
        lockForm(null, mine);
      }
      renderReviews(list);
    })
    .catch(function () {
      var list = localReviews();
      var mine = getSavedMyReview();
      if (isDeviceRated()) lockForm(null, mine);
      renderReviews(list);
    });

  /* ---------- Dedicated reviews page controls ---------- */
  var drawerBtn = $("#toggle-review-drawer");
  var drawer = $("#review-drawer");
  if (drawerBtn && drawer) {
    drawerBtn.addEventListener("click", function () {
      var isOpen = !drawer.hidden;
      drawer.hidden = isOpen;
      drawerBtn.setAttribute("aria-expanded", String(!isOpen));
      drawerBtn.textContent = isOpen ? "Rate & Write a Review" : "Close Review Form";
    });
  }

  var catFilterWrap = $("#reviews-cat-filter");
  if (catFilterWrap) {
    var params = new URLSearchParams(window.location.search);
    var urlCat = params.get("category");
    if (urlCat) {
      filterState.category = urlCat;
      $$(".review-chip", catFilterWrap).forEach(function (x) {
        x.classList.toggle("is-active", x.getAttribute("data-filter-cat") === urlCat);
      });
    }
    $$(".review-chip", catFilterWrap).forEach(function (btn) {
      btn.addEventListener("click", function () {
        filterState.category = btn.getAttribute("data-filter-cat") || "All";
        $$(".review-chip", catFilterWrap).forEach(function (x) { x.classList.toggle("is-active", x === btn); });
        renderReviews(allReviews);
      });
    });
  }

  var starSelect = $("#reviews-star-filter");
  var setStarFilter = function (star) {
    filterState.star = star;
    if (starSelect) starSelect.value = String(star);
    renderReviews(allReviews);
  };

  if (starSelect) {
    starSelect.addEventListener("change", function () {
      setStarFilter(parseInt(starSelect.value, 10) || 0);
    });
  }

  var barsWrap = $("#rating-bars");
  if (barsWrap) {
    $$(".rating-bar-row", barsWrap).forEach(function (row) {
      row.addEventListener("click", function () {
        var star = parseInt(row.getAttribute("data-star"), 10) || 0;
        setStarFilter(filterState.star === star ? 0 : star);
      });
    });
  }

  var searchInput = $("#reviews-search");
  if (searchInput) {
    searchInput.addEventListener("input", function () {
      filterState.search = searchInput.value.trim();
      renderReviews(allReviews);
    });
  }

  var sortSelect = $("#reviews-sort");
  if (sortSelect) {
    sortSelect.addEventListener("change", function () {
      filterState.sort = sortSelect.value || "newest";
      renderReviews(allReviews);
    });
  }

  /* ---------- Review form + star picker ---------- */
  var reviewForm = $("#review-form");
  if (!reviewForm) return;

  var chips = $$("#review-category .review-chip");
  var starButtons = $$("#star-picker .star-btn");
  var starHint = $("#star-hint");
  var quickRateBtn = $("#quick-rate-btn");
  var submitBtn = reviewForm.querySelector('button[type="submit"]');
  var fileInput = $("#review-images");
  var dropButton = $("#review-drop");
  var previewBox = $("#review-previews");
  var textArea = $("#review-text");
  var charCount = $("#review-char-count");
  var category = "Feedback";
  var rating = 0;
  var selected = [];

  var syncSubmitLabels = function () {
    var hasText = textArea && textArea.value.trim().length > 0;
    if (quickRateBtn) {
      var showQuick = rating >= 1 && !reviewForm.classList.contains("is-locked");
      quickRateBtn.hidden = !showQuick;
      if (showQuick) quickRateBtn.textContent = "Submit " + rating + "★ rating";
    }
    if (submitBtn) {
      submitBtn.textContent = (rating >= 1 && !hasText)
        ? "Submit " + rating + "★ rating"
        : "Publish rating & review";
    }
  };

  if (quickRateBtn) {
    quickRateBtn.addEventListener("click", function () {
      if (reviewForm.classList.contains("is-locked") || rating < 1) return;
      if (typeof reviewForm.requestSubmit === "function") {
        reviewForm.requestSubmit();
      } else {
        reviewForm.dispatchEvent(new Event("submit", { cancelable: true, bubbles: true }));
      }
    });
  }

  var paintStars = function (hoverVal) {
    var activeVal = hoverVal || rating;
    starButtons.forEach(function (btn) {
      var val = parseInt(btn.getAttribute("data-rating"), 10);
      btn.classList.toggle("is-selected", !hoverVal && val <= rating);
      btn.classList.toggle("is-hover", !!hoverVal && val <= hoverVal);
      btn.setAttribute("aria-checked", String(val === rating));
    });
    if (starHint) {
      starHint.textContent = activeVal ? RATING_LABELS[activeVal] : "Tap a star to rate";
      starHint.classList.toggle("has-value", activeVal > 0);
    }
    if (!hoverVal) syncSubmitLabels();
  };

  starButtons.forEach(function (btn) {
    var val = parseInt(btn.getAttribute("data-rating"), 10);
    btn.addEventListener("mouseenter", function () { paintStars(val); });
    btn.addEventListener("mouseleave", function () { paintStars(0); });
    btn.addEventListener("click", function () {
      rating = val;
      paintStars(0);
    });
    btn.addEventListener("keydown", function (e) {
      if (e.key === "ArrowRight" || e.key === "ArrowUp") {
        e.preventDefault();
        rating = Math.min(5, (rating || 0) + 1);
        paintStars(0);
      } else if (e.key === "ArrowLeft" || e.key === "ArrowDown") {
        e.preventDefault();
        rating = Math.max(1, (rating || 2) - 1);
        paintStars(0);
      }
    });
  });

  if (textArea && charCount) {
    var updateCharCount = function () {
      charCount.textContent = textArea.value.length + " / 1000";
      syncSubmitLabels();
    };
    textArea.addEventListener("input", updateCharCount);
    updateCharCount();
  }

  chips.forEach(function (c) {
    c.addEventListener("click", function () {
      category = c.getAttribute("data-category");
      chips.forEach(function (x) { x.classList.toggle("is-active", x === c); });
    });
  });

  var renderPreviews = function () {
    if (!previewBox) return;
    previewBox.innerHTML = "";
    selected.forEach(function (item, i) {
      var box = document.createElement("div");
      box.className = "review-preview";
      var img = document.createElement("img");
      img.src = item.url;
      img.alt = "Screenshot preview " + (i + 1);
      var remove = document.createElement("button");
      remove.type = "button";
      remove.textContent = "×";
      remove.setAttribute("aria-label", "Remove screenshot " + (i + 1));
      remove.addEventListener("click", function () {
        URL.revokeObjectURL(item.url);
        selected.splice(i, 1);
        renderPreviews();
      });
      box.appendChild(img);
      box.appendChild(remove);
      previewBox.appendChild(box);
    });
  };

  var setStatus = function (msg, kind) {
    var el = $("#review-status");
    if (!el) return;
    el.textContent = msg;
    el.className = "review-status" + (kind ? " is-" + kind : "");
  };

  var addFiles = function (files) {
    Array.prototype.forEach.call(files, function (file) {
      if (selected.length >= 2) { setStatus("You can attach up to 2 screenshots.", "error"); return; }
      if (!/^image\/(png|jpeg|webp)$/.test(file.type)) { setStatus("Only PNG, JPG or WEBP screenshots are supported.", "error"); return; }
      if (file.size > 1.5 * 1024 * 1024) { setStatus("Each screenshot must be under 1.5 MB.", "error"); return; }
      selected.push({ file: file, url: URL.createObjectURL(file) });
    });
    renderPreviews();
    if (fileInput) fileInput.value = "";
  };

  if (dropButton && fileInput) {
    dropButton.addEventListener("click", function () { fileInput.click(); });
    fileInput.addEventListener("change", function () { addFiles(fileInput.files || []); });
  }

  var readFile = function (file) {
    return new Promise(function (resolve, reject) {
      var reader = new FileReader();
      reader.onload = function () { resolve(reader.result); };
      reader.onerror = reject;
      reader.readAsDataURL(file);
    });
  };

  var resetForm = function () {
    rating = 0;
    paintStars(0);
    category = "Feedback";
    chips.forEach(function (x) { x.classList.toggle("is-active", x.getAttribute("data-category") === "Feedback"); });
    if (textArea) textArea.value = "";
    if (charCount) charCount.textContent = "0 / 1000";
    selected.forEach(function (item) { URL.revokeObjectURL(item.url); });
    selected = [];
    renderPreviews();
  };

  if (isDeviceRated()) {
    lockForm(null, getSavedMyReview());
  }

  reviewForm.addEventListener("submit", function (e) {
    e.preventDefault();
    if (isDeviceRated()) {
      setStatus("You have already rated Kryon Launcher from this device.", "error");
      lockForm(null, getSavedMyReview());
      return;
    }

    var text = textArea ? textArea.value.trim() : "";
    var name = $("#review-name") ? $("#review-name").value.trim() : "";

    if (rating < 1 || rating > 5) {
      setStatus("Please tap a star from 1 to 5 to rate Kryon Launcher.", "error");
      return;
    }
    if (text.length > 1000) {
      setStatus("Your review must be under 1000 characters.", "error");
      return;
    }

    setStatus("Publishing…");
    Promise.all(selected.map(function (s) { return readFile(s.file); }))
      .then(function (images) {
        return fetch(API_BASE + "/api/reviews", {
          method: "POST",
          headers: { "content-type": "application/json" },
          body: JSON.stringify({
            rating: rating,
            name: name,
            category: category,
            text: text,
            images: images,
            deviceId: getDeviceId()
          })
        });
      })
      .then(function (r) {
        return r.json().catch(function () { return null; }).then(function (data) {
          return { status: r.status, ok: r.ok, data: data };
        });
      })
      .then(function (res) {
        if (res.status === 409 || (res.data && res.data.alreadyRated && !res.ok)) {
          markDeviceRated();
          lockForm(null, getSavedMyReview());
          setStatus((res.data && res.data.error) || "You have already rated from this device.", "error");
          return;
        }
        if (!res.ok || !res.data || !Array.isArray(res.data.reviews)) {
          throw new Error("fallback");
        }
        markDeviceRated();
        if (typeof res.data.count === "number") {
          serverSummary = {
            count: res.data.count,
            average: Number(res.data.average) || 0,
            distribution: Array.isArray(res.data.distribution) ? res.data.distribution : [0, 0, 0, 0, 0]
          };
        }
        if (res.data.myReview) saveMyReview(res.data.myReview);
        renderReviews(res.data.reviews);
        setStatus("Rating & review published. Thank you!", "ok");
        resetForm();
        lockForm(null, res.data.myReview || getSavedMyReview());
      })
      .catch(function () {
        if (isDeviceRated()) {
          lockForm(null, getSavedMyReview());
          setStatus("You have already rated Kryon Launcher from this device.", "error");
          return;
        }
        return Promise.all(selected.map(function (s) { return readFile(s.file); })).then(function (images) {
          var local = localReviews();
          var dev = getDeviceId();
          var entry = {
            id: String(Date.now()),
            name: name || "Anonymous",
            rating: rating,
            category: category,
            text: text,
            images: images,
            device: dev,
            date: new Date().toISOString()
          };
          local.unshift(entry);
          var saved = local.slice(0, 60);
          localStorage.setItem(localKey, JSON.stringify(saved));
          markDeviceRated();
          saveMyReview(entry);
          renderReviews(saved);
          setStatus("Saved on this device — thank you for rating!", "ok");
          resetForm();
          lockForm(null, entry);
        });
      });
  });

  var gh = $("#review-github");
  if (gh) {
    gh.addEventListener("click", function () {
      var text = textArea ? textArea.value.trim() : "";
      var title = "[" + category + "] " + (text.slice(0, 64) || "Kryon feedback");
      var body = "Category: " + category +
        (rating ? "\nRating: " + rating + "/5" : "") +
        "\n\n" + text +
        (selected.length ? "\n\nScreenshots are attached to the review on kryonlauncher.pages.dev." : "") +
        "\n\n---\nSent from kryonlauncher.pages.dev";
      gh.href = "https://github.com/NawzBlaze/Kryon-Launcher/issues/new?title=" +
        encodeURIComponent(title) + "&body=" + encodeURIComponent(body);
    });
  }
})();
