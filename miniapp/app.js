(() => {
  const video = document.getElementById("preview");
  const placeholder = document.getElementById("placeholder");
  const startButton = document.getElementById("start");
  const stopButton = document.getElementById("stop");
  const cameraSelect = document.getElementById("camera");
  const status = document.getElementById("status");
  const liveState = document.getElementById("liveState");
  let stream = null;

  function setStatus(message) {
    status.textContent = message;
  }

  function stopPreview() {
    if (stream) {
      stream.getTracks().forEach(track => track.stop());
      stream = null;
    }
    video.pause();
    video.srcObject = null;
    video.style.display = "none";
    placeholder.hidden = false;
    startButton.disabled = false;
    stopButton.disabled = true;
    cameraSelect.disabled = false;
    liveState.textContent = "متوقف";
    liveState.classList.remove("active");
    setStatus("تم إيقاف الكاميرا والميكروفون.");
  }

  startButton.addEventListener("click", async () => {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      setStatus("المتصفح أو Telegram WebView لا يدعم الوصول إلى الكاميرا هنا. افتح رابط HTTPS في متصفح حديث.");
      return;
    }
    startButton.disabled = true;
    setStatus("بانتظار إذن الكاميرا والميكروفون من Android...");
    try {
      stream = await navigator.mediaDevices.getUserMedia({
        audio: true,
        video: { facingMode: { ideal: cameraSelect.value }, width: { ideal: 1280 }, height: { ideal: 720 } }
      });
      video.srcObject = stream;
      video.style.display = "block";
      placeholder.hidden = true;
      await video.play();
      stopButton.disabled = false;
      cameraSelect.disabled = true;
      liveState.textContent = "المعاينة تعمل";
      liveState.classList.add("active");
      setStatus("المعاينة محلية على هذا الجهاز. لم يتم بثها أو رفعها إلى الإنترنت.");
    } catch (error) {
      stream = null;
      startButton.disabled = false;
      setStatus("تعذر بدء المعاينة: " + (error && error.message ? error.message : "تم رفض الإذن أو تعذر الوصول إلى الجهاز."));
    }
  });

  stopButton.addEventListener("click", stopPreview);
  window.addEventListener("pagehide", stopPreview);
  document.addEventListener("visibilitychange", () => {
    if (document.hidden && stream) stopPreview();
  });

  const tg = window.Telegram && window.Telegram.WebApp;
  if (tg) {
    tg.ready();
    tg.expand();
    tg.onEvent("viewportChanged", () => {});
  }
})();