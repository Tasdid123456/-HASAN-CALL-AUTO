(() => {
  if (window.__HASAN_VOICE_BOOST_INSTALLED__) return;
  window.__HASAN_VOICE_BOOST_INSTALLED__ = true;

  const CONFIG = {
    enabled: true,
    voiceGain: 5.0,   // প্রতি বক্সে 5x (৪ বক্সে মোট 20x)
    echoGain: 3.0,    // ইকো 3x
    beatsGain: 3.0,   // বিটস 3x
    echoDelay: 0.22,
    echoFeedback: 0.32,
    aec: false        // Raw 20x শক্তির জন্য WebRTC ডাকার বন্ধ থাকবে
  };

  let currentRole = null;
  let roleWaiters = [];
  let nativeModeActive = false;
  const activeDspNodes = new Set();

  // স্মুথ রিং বাফার (সব বক্সে একটানা শব্দ ধরে রাখার জন্য)
  const RING_SIZE = 24576;
  const ringBuffer = new Float32Array(RING_SIZE);
  let writeIdx = 0;
  let readIdx = 0;
  let bufferedSamples = 0;
  let playbackStarted = false;

  function pushFloatSamples(floatArr) {
    for (let i = 0; i < floatArr.length; i++) {
      ringBuffer[writeIdx] = floatArr[i];
      writeIdx = (writeIdx + 1) % RING_SIZE;
      if (bufferedSamples < RING_SIZE) {
        bufferedSamples++;
      } else {
        readIdx = (readIdx + 1) % RING_SIZE;
      }
    }
    if (!playbackStarted && bufferedSamples >= 2048) {
      playbackStarted = true;
    }
    // বেশি দেরি জমলে রিয়েল-টাইমে সিঙ্ক করা
    if (bufferedSamples > 8192) {
      readIdx = (writeIdx - 2048 + RING_SIZE) % RING_SIZE;
      bufferedSamples = 2048;
    }
  }

  function int16ToBase64(float32Arr) {
    const int16 = new Int16Array(float32Arr.length);
    for (let i = 0; i < float32Arr.length; i++) {
      let s = float32Arr[i];
      if (s > 1) s = 1;
      else if (s < -1) s = -1;
      int16[i] = s < 0 ? s * 32768 : s * 32767;
    }
    const bytes = new Uint8Array(int16.buffer);
    let bin = "";
    for (let i = 0; i < bytes.length; i++) {
      bin += String.fromCharCode(bytes[i]);
    }
    return btoa(bin);
  }

  function base64ToFloat32(b64) {
    const bin = atob(b64);
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) {
      bytes[i] = bin.charCodeAt(i);
    }
    const int16 = new Int16Array(bytes.buffer);
    const out = new Float32Array(int16.length);
    for (let i = 0; i < int16.length; i++) {
      out[i] = int16[i] / 32768.0;
    }
    return out;
  }

  function sendToService(payload) {
    window.postMessage({ source: "HASAN_INJECTOR", payload }, "*");
  }

  // Android Native WebView (MicBroadcaster.kt) থেকে আসা অডিও রিসিভ
  window.__HASAN_INJECT_PCM__ = function (b64) {
    nativeModeActive = true;
    try {
      pushFloatSamples(base64ToFloat32(b64));
    } catch (e) {}
  };

  window.addEventListener("message", (event) => {
    if (event.source !== window || !event.data || event.data.source !== "HASAN_SERVICE") {
      return;
    }
    const msg = event.data.payload;
    if (!msg) return;

    if (msg.type === "CONFIG_UPDATE") {
      if (typeof msg.enabled === "boolean") CONFIG.enabled = msg.enabled;
      if (typeof msg.voiceGain === "number") CONFIG.voiceGain = msg.voiceGain;
      if (typeof msg.echoGain === "number") CONFIG.echoGain = msg.echoGain;
      if (typeof msg.beatsGain === "number") CONFIG.beatsGain = msg.beatsGain;
      if (typeof msg.aec === "boolean") CONFIG.aec = msg.aec;

      activeDspNodes.forEach((n) => {
        try {
          n.voiceGain.gain.value = CONFIG.enabled ? CONFIG.voiceGain : 1.0;
          n.echoGain.gain.value = CONFIG.enabled ? CONFIG.echoGain : 0.0;
          n.beatsGain.gain.value = CONFIG.enabled ? CONFIG.beatsGain : 0.0;
        } catch (e) {}
      });
    } else if (msg.type === "MIC_ROLE") {
      currentRole = msg.role;
      const list = roleWaiters.slice();
      roleWaiters = [];
      list.forEach((resolve) => resolve(currentRole));
    } else if (msg.type === "AUDIO_FRAME") {
      if (currentRole === "SLAVE" && msg.pcm) {
        try {
          pushFloatSamples(base64ToFloat32(msg.pcm));
        } catch (e) {}
      }
    }
  });

  function requestMicRole() {
    if (nativeModeActive) return Promise.resolve("NATIVE_SLAVE");
    return new Promise((resolve) => {
      roleWaiters.push(resolve);
      sendToService({ type: "REQUEST_MIC_ROLE" });
      setTimeout(() => {
        const idx = roleWaiters.indexOf(resolve);
        if (idx !== -1) {
          roleWaiters.splice(idx, 1);
          resolve("MASTER");
        }
      }, 350);
    });
  }

  // প্রতিটি বক্সে Voice 5x (মোট 20x) + Echo 3x + Beats 3x প্রসেসিং ইঞ্জিন
  function attachSoundSystem(ctx, sourceNode, rawTapSource) {
    // ১. মূল কথা (Voice 5x প্রতি বক্সে -> ৪ বক্সে 20x)
    const voiceHP = ctx.createBiquadFilter();
    voiceHP.type = "highpass";
    voiceHP.frequency.value = 110; // বেজের সাথে না মিশে ভয়েস স্পষ্ট ও তীক্ষ্ণ রাখবে

    const voiceMid = ctx.createBiquadFilter();
    voiceMid.type = "peaking";
    voiceMid.frequency.value = 2000;
    voiceMid.Q.value = 0.9;
    voiceMid.gain.value = 5.0; // মানুষের কথার শক্তি বাড়ানো

    const voiceGain = ctx.createGain();
    voiceGain.gain.value = CONFIG.enabled ? CONFIG.voiceGain : 1.0;

    sourceNode.connect(voiceHP);
    voiceHP.connect(voiceMid);
    voiceMid.connect(voiceGain);

    // ২. বিটস / সাব-বেজ (Beats 3x)
    const beatsFilter = ctx.createBiquadFilter();
    beatsFilter.type = "lowpass";
    beatsFilter.frequency.value = 150;

    const beatsGain = ctx.createGain();
    beatsGain.gain.value = CONFIG.enabled ? CONFIG.beatsGain : 0.0;

    sourceNode.connect(beatsFilter);
    beatsFilter.connect(beatsGain);

    // ৩. ইকো সাউন্ড সিস্টেম (Echo 3x)
    const delayNode = ctx.createDelay(1.0);
    delayNode.delayTime.value = CONFIG.echoDelay;

    const echoTone = ctx.createBiquadFilter();
    echoTone.type = "lowpass";
    echoTone.frequency.value = 2200;

    const feedback = ctx.createGain();
    feedback.gain.value = CONFIG.echoFeedback;

    const echoGain = ctx.createGain();
    echoGain.gain.value = CONFIG.enabled ? CONFIG.echoGain : 0.0;

    sourceNode.connect(delayNode);
    delayNode.connect(echoTone);
    echoTone.connect(feedback);
    feedback.connect(delayNode);
    echoTone.connect(echoGain);

    // মাস্টার আউটপুট (কোনো লিমিটার ছাড়া সরাসরি WebRTC-তে)
    const mixBus = ctx.createGain();
    mixBus.gain.value = 1.0;

    voiceGain.connect(mixBus);
    beatsGain.connect(mixBus);
    echoGain.connect(mixBus);

    const nodeRef = { voiceGain, echoGain, beatsGain };
    activeDspNodes.add(nodeRef);

    const dest = ctx.createMediaStreamDestination();
    mixBus.connect(dest);

    let tapNode = null;
    let muteSink = null;

    // Master বক্স হলে পরিষ্কার 1x কাঁচা মাইক বাকি ৩ বক্সে পাঠানো (যাতে প্রতিটি বক্স নিজে 5x করে)
    if (rawTapSource) {
      tapNode = ctx.createScriptProcessor(1024, 1, 1);
      muteSink = ctx.createGain();
      muteSink.gain.value = 0.0;

      tapNode.onaudioprocess = (ev) => {
        const input = ev.inputBuffer.getChannelData(0);
        sendToService({
          type: "AUDIO_FRAME",
          pcm: int16ToBase64(input),
          sampleRate: ctx.sampleRate
        });
      };

      rawTapSource.connect(tapNode);
      tapNode.connect(muteSink);
      muteSink.connect(ctx.destination);
    }

    return {
      stream: dest.stream,
      cleanup: () => {
        activeDspNodes.delete(nodeRef);
        try {
          if (tapNode) tapNode.disconnect();
          if (muteSink) muteSink.disconnect();
        } catch (e) {}
      }
    };
  }

  // Slave ও Native বক্সের জন্য রিং-বাফার স্ট্রিম (প্রতিটি বক্সে 5x + 3x + 3x চলবে)
  function createSyncedBoxStream() {
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    const ctx = new AudioCtx();
    if (ctx.state === "suspended") ctx.resume().catch(() => {});

    const playerNode = ctx.createScriptProcessor(1024, 1, 1);
    const muteSink = ctx.createGain();
    muteSink.gain.value = 0.0;

    playerNode.onaudioprocess = (ev) => {
      const out = ev.outputBuffer.getChannelData(0);
      if (!playbackStarted) {
        out.fill(0);
        return;
      }
      for (let i = 0; i < out.length; i++) {
        if (bufferedSamples > 0) {
          out[i] = ringBuffer[readIdx];
          readIdx = (readIdx + 1) % RING_SIZE;
          bufferedSamples--;
        } else {
          out[i] = 0;
          playbackStarted = false;
        }
      }
    };

    playerNode.connect(muteSink);
    muteSink.connect(ctx.destination);

    // প্রতিটি Slave বক্সও তার নিজস্ব 5x Voice + 3x Echo + 3x Beats চালাবে
    const dsp = attachSoundSystem(ctx, playerNode, null);
    const outStream = dsp.stream;

    outStream.getAudioTracks().forEach((track) => {
      const origStop = track.stop.bind(track);
      track.stop = () => {
        dsp.cleanup();
        try { playerNode.disconnect(); } catch (e) {}
        if (ctx.state !== "closed") ctx.close().catch(() => {});
        return origStop();
      };
    });

    return outStream;
  }

  // getUserMedia হুক
  if (navigator.mediaDevices && navigator.mediaDevices.getUserMedia) {
    const origGetUserMedia = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);

    navigator.mediaDevices.getUserMedia = async function (constraints) {
      const modConstraints = constraints ? { ...constraints } : {};
      const wantsAudio = Boolean(modConstraints.audio);
      const wantsVideo = Boolean(modConstraints.video);

      if (!wantsAudio) {
        return origGetUserMedia(modConstraints);
      }

      const role = await requestMicRole();

      if (role === "SLAVE" || role === "NATIVE_SLAVE") {
        const audioStream = createSyncedBoxStream();
        if (wantsVideo) {
          try {
            const vidStream = await origGetUserMedia({ video: modConstraints.video, audio: false });
            vidStream.getVideoTracks().forEach((vt) => audioStream.addTrack(vt));
          } catch (e) {}
        }
        return audioStream;
      }

      // MASTER বক্স: সর্বোচ্চ শক্তির জন্য AGC ও NoiseSuppression বন্ধ
      const audioOpts = {
        echoCancellation: CONFIG.aec,
        autoGainControl: false,
        noiseSuppression: false
      };
      if (modConstraints.audio === true) {
        modConstraints.audio = audioOpts;
      } else if (typeof modConstraints.audio === "object") {
        modConstraints.audio = { ...modConstraints.audio, ...audioOpts };
      }

      const rawStream = await origGetUserMedia(modConstraints);
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      const ctx = new AudioCtx();
      if (ctx.state === "suspended") ctx.resume().catch(() => {});

      const source = ctx.createMediaStreamSource(rawStream);
      const dsp = attachSoundSystem(ctx, source, source);

      const finalStream = new MediaStream();
      dsp.stream.getAudioTracks().forEach((track) => {
        const origStop = track.stop.bind(track);
        track.stop = () => {
          dsp.cleanup();
          rawStream.getTracks().forEach((t) => t.stop());
          if (ctx.state !== "closed") ctx.close().catch(() => {});
          sendToService({ type: "RELEASE_MIC" });
          return origStop();
        };
        finalStream.addTrack(track);
      });

      rawStream.getVideoTracks().forEach((vt) => finalStream.addTrack(vt));
      return finalStream;
    };
  }
})();
