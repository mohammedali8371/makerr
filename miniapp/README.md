# Makerr Mini App — Camera Preview Test

This is a visible, user-initiated local camera/microphone preview prototype.

## Run
Serve this directory over HTTPS, then open `index.html` in a modern browser or supported Telegram WebView.

## Current scope
- Requests camera and microphone only after the user presses **بدء المعاينة**.
- Shows a local video preview and a visible running state.
- Provides a stop button and releases media tracks when the page is hidden or closed.
- Does not upload, record, relay, or stream media to another device or server.

## Not implemented yet
Real live broadcasting requires authenticated WebRTC signaling, a receiving viewer, session authorization, and explicit start/stop controls on both ends. This prototype intentionally does not pretend local preview is remote live streaming.
