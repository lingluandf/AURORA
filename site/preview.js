(() => {
  const slides = [
    {
      title: "音效预设",
      note: "查看当前曲线，切换声音预设。",
      image: "./img/shot-tone.webp",
      alt: "AURORA 音效页，显示当前曲线和预设列表"
    },
    {
      title: "六段均衡",
      note: "调节各频段，保存自己的预设。",
      image: "./img/shot-eq.webp",
      alt: "AURORA 均衡页，显示曲线和六个频段滑杆"
    },
    {
      title: "曲线社区",
      note: "分享自己的声音，找其他玩家的曲线。",
      image: "./img/shot-community.webp",
      alt: "AURORA 社区页，显示分享曲线和账号入口"
    }
  ];
  const preview = document.querySelector("#preview");
  const list = document.querySelector("#preview-tabs");
  const tabs = Array.from(list.querySelectorAll('[role="tab"]'));
  const panel = document.querySelector("#preview-panel");
  const picture = document.querySelector("#preview-image");
  const title = document.querySelector("#preview-title");
  const note = document.querySelector("#preview-note");
  const playback = document.querySelector("#preview-playback");
  const expand = document.querySelector("#preview-expand");
  const dialog = document.querySelector("#preview-dialog");
  const close = document.querySelector("#preview-close");
  const zoomPicture = document.querySelector("#preview-zoom-image");
  const motion = matchMedia("(prefers-reduced-motion: reduce)");
  let slideAnimations = [];
  let active = -1;
  let playing = Boolean(playback) && !motion.matches;
  let inView = !("IntersectionObserver" in window);
  let timer;

  function selectSlide(index) {
    if (index === active) return;
    const animate = active >= 0 && !motion.matches && typeof picture.animate === "function";
    const offset = active < 0 || index > active ? 10 : -10;
    active = index;
    const slide = slides[index];

    list.style.setProperty("--preview-index", String(index));
    tabs.forEach((tab, position) => {
      tab.setAttribute("aria-selected", String(position === index));
      tab.tabIndex = position === index ? 0 : -1;
    });
    panel.setAttribute("aria-labelledby", tabs[index].id);
    picture.src = slide.image;
    picture.alt = slide.alt;
    title.textContent = slide.title;
    note.textContent = slide.note;

    cancelSlideAnimations();
    if (animate) {
      const timing = { duration: 470, easing: "cubic-bezier(.18,.7,.26,1)" };
      slideAnimations = [
        picture.animate([
          { opacity: 0.38, transform: `translateY(${offset}px) scale(1.035)` },
          { opacity: 1, transform: "translateY(0) scale(1)" }
        ], timing),
        title.parentElement.animate([
          { opacity: 0.65, transform: `translateY(${offset * 0.6}px)` },
          { opacity: 1, transform: "translateY(0)" }
        ], timing)
      ];
    }
  }

  function cancelSlideAnimations() {
    slideAnimations.forEach(animation => animation.cancel());
    slideAnimations = [];
  }

  function schedule() {
    clearTimeout(timer);
    if (!playing || !inView || document.hidden) return;
    timer = setTimeout(() => {
      selectSlide((active + 1) % slides.length);
      schedule();
    }, 4200);
  }

  function setPlaying(value) {
    playing = value;
    if (playback) playback.textContent = playing ? "暂停演示" : "播放演示";
    schedule();
  }

  tabs.forEach((tab, index) => {
    tab.addEventListener("click", () => {
      setPlaying(false);
      selectSlide(index);
    });
    tab.addEventListener("keydown", (event) => {
      let next;
      switch (event.key) {
        case "ArrowLeft": next = (index + tabs.length - 1) % tabs.length; break;
        case "ArrowRight": next = (index + 1) % tabs.length; break;
        case "Home": next = 0; break;
        case "End": next = tabs.length - 1; break;
        default: return;
      }
      event.preventDefault();
      setPlaying(false);
      selectSlide(next);
      tabs[next].focus();
    });
  });

  panel.setAttribute("role", "tabpanel");
  selectSlide(0);
  list.hidden = false;
  if (!playback) return;
  playback.hidden = false;
  slides.slice(1).forEach(slide => {
    const preload = new Image();
    preload.src = slide.image;
  });
  playback.addEventListener("click", () => setPlaying(!playing));
  preview.addEventListener("focusin", event => {
    if (event.target !== playback && playing) setPlaying(false);
  });
  document.addEventListener("visibilitychange", schedule);
  motion.addEventListener?.("change", event => {
    if (!event.matches) return;
    cancelSlideAnimations();
    setPlaying(false);
  });
  if ("IntersectionObserver" in window) {
    const observer = new IntersectionObserver(([entry]) => {
      inView = entry.intersectionRatio >= 0.25;
      schedule();
    }, { threshold: [0, 0.25] });
    observer.observe(preview);
  }
  setPlaying(playing);

  if (!expand || !dialog?.showModal || !close || !zoomPicture) return;
  expand.hidden = false;
  let activeTransition;

  function resizePreview(setOpen) {
    activeTransition?.skipTransition();
    const update = () => {
      if (dialog.open === setOpen) return;
      document.documentElement.classList.toggle("preview-expanded", setOpen);
      if (setOpen) {
        expand.focus({ preventScroll: true });
        dialog.showModal();
      } else {
        dialog.close();
        expand.focus({ preventScroll: true });
      }
    };
    if (motion.matches || !document.startViewTransition) {
      update();
      return;
    }
    const transition = document.startViewTransition(update);
    activeTransition = transition;
    const finish = () => {
      if (activeTransition === transition) activeTransition = undefined;
    };
    transition.finished.then(finish, finish);
  }

  expand.addEventListener("click", () => {
    setPlaying(false);
    cancelSlideAnimations();
    zoomPicture.src = picture.src;
    zoomPicture.alt = picture.alt;
    resizePreview(true);
  });

  function closePreview() {
    resizePreview(false);
  }

  close.addEventListener("click", closePreview);
  dialog.addEventListener("cancel", event => {
    event.preventDefault();
    closePreview();
  });
  dialog.addEventListener("click", event => {
    if (event.target === dialog) closePreview();
  });
})();
