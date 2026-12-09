import asyncio
import hmac
import logging
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Optional
from fastapi import FastAPI, HTTPException, Header, Request, UploadFile, File
from fastapi.responses import HTMLResponse, JSONResponse, Response
from pydantic import BaseModel, Field

from . import __version__
from .config import get_app_assets_dir, get_app_data_dir, settings
from .generator import PatternGenerator
from .ipp import discover_printers
from .notifier import Notifier
from .printer import EpsonPrinterClient, PrinterStatus, PurgeJobStatus
from .daemon import NozzleGuardianDaemon
from .scanner import analyze_nozzle_sheet

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(name)s: %(message)s"
)
logger = logging.getLogger("nozzle_guardian.main")

def _resolve_dir(target_path: str, fallback_path: str) -> str:
    p = Path(target_path)
    try:
        p.mkdir(parents=True, exist_ok=True)
        return str(p)
    except (PermissionError, OSError):
        fb = Path(fallback_path).resolve()
        fb.mkdir(parents=True, exist_ok=True)
        return str(fb)

generator = PatternGenerator(assets_dir=_resolve_dir(get_app_assets_dir(), "assets"))
notifier = Notifier(settings)
daemon = NozzleGuardianDaemon(state_dir=_resolve_dir(get_app_data_dir(), "data"), alert_callback=notifier.send_alert)
printer_client = EpsonPrinterClient(
    host=daemon.printer_client.host,
    port=daemon.printer_client.port,
    use_tls=daemon.printer_client.use_tls,
    preferred_media=daemon.printer_client.preferred_media,
    preferred_format=daemon.printer_client.preferred_format,
    preferred_media_type=daemon.printer_client.preferred_media_type,
    preferred_ink_profile=daemon.printer_client.preferred_ink_profile,
)


@asynccontextmanager
async def lifespan(app: FastAPI):
    logger.info("Initializing Nozzle Guardian...")
    logger.info(f"Configured printer target: {settings.printer.host}:{settings.printer.port}")
    if not settings.allow_unauthenticated:
        logger.info("Security: API Key authentication is ENFORCED for all state and mutating routes.")
    else:
        logger.warning("Security Warning: Running with ALLOW_UNAUTHENTICATED=true.")
    try:
        generator.ensure_all_patterns()
        logger.info("Purge patterns verified and ready.")
    except Exception as e:
        logger.warning(f"Could not pre-render all patterns on startup: {e}")
        
    daemon.start()
    yield
    daemon.stop()
    logger.info("Shutting down Nozzle Guardian...")


app = FastAPI(
    title="Nozzle Guardian",
    description="Proactive anti-clogging, diagnostic inspection, and surgical single-nozzle purge daemon",
    version=__version__,
    lifespan=lifespan
)


def _select_doc_format(status: PrinterStatus) -> str:
    return printer_client.negotiate_format(status.supported_formats)


def _assert_inkjet_ready(status: PrinterStatus) -> None:
    if not status.online:
        raise HTTPException(
            status_code=503,
            detail=f"Printer at {settings.printer.host} is offline or unreachable."
        )
    if getattr(status, "printer_kind", "inkjet") == "laser":
        raise HTTPException(
            status_code=422,
            detail="Laser/LED printer detected: anti-clogging ink purges are disabled to protect toner hardware."
        )
    if getattr(status, "is_media_empty", False):
        raise HTTPException(
            status_code=422,
            detail="Printer tray is empty (media-empty): load A4/Letter paper before triggering a purge."
        )


class PurgeResponse(BaseModel):
    success: bool
    mode: str
    message: str


class AutoPurgeToggleRequest(BaseModel):
    enabled: bool


class DaemonConfigRequest(BaseModel):
    printer_host: Optional[str] = None
    printer_port: Optional[int] = None
    use_tls: Optional[bool] = None
    inactivity_threshold_days: Optional[int] = None
    auto_purge_enabled: Optional[bool] = None
    media_size: Optional[str] = None
    preferred_format: Optional[str] = None
    media_type: Optional[str] = None
    ink_profile: Optional[str] = None


class SurgicalPurgeRequest(BaseModel):
    channel: str = Field(..., description="Target color channel ('cyan', 'magenta', 'yellow', 'black', 'pb'/'photo_black', 'gy'/'gray')")
    step: int = Field(..., ge=1, le=10, description="Target nozzle step number (1 to 10)")
    bursts: int = Field(default=5, ge=1, le=9, description="Number of acoustic micro-burst lines (1-9)")


_LOOPBACK_HOSTS = ("127.0.0.1", "::1")


def _is_ha_ingress(request: Request) -> bool:
    client_ip = (request.client.host if request.client else "") or ""
    return bool(request.headers.get("X-Ingress-Path")) and (
        client_ip.startswith("172.30.32.") or client_ip in _LOOPBACK_HOSTS
    )


def _is_trusted_ui_client(request: Request) -> bool:
    client_ip = (request.client.host if request.client else "") or ""
    return client_ip in _LOOPBACK_HOSTS or _is_ha_ingress(request)


def _verify_api_key(x_api_key: Optional[str], request: Optional[Request] = None):
    if settings.allow_unauthenticated:
        return
    if request is not None and _is_ha_ingress(request):
        return
    provided = x_api_key or ""
    if not provided and request is not None:
        auth_hdr = request.headers.get("Authorization", "")
        if auth_hdr.lower().startswith("bearer "):
            provided = auth_hdr[7:].strip()
    expected = settings.api_key or ""
    if not expected or not provided or not hmac.compare_digest(provided, expected):
        raise HTTPException(status_code=401, detail="Unauthorized: invalid or missing API key.")


@app.get("/health")
async def health():
    return {
        "status": "ok",
        "auth_enforced": not settings.allow_unauthenticated
    }


@app.get("/status", response_model=PrinterStatus)
async def get_printer_status(request: Request, x_api_key: Optional[str] = Header(None)):
    _verify_api_key(x_api_key, request)
    client = daemon.printer_client if daemon.printer_client.host else printer_client
    status = await client.get_status()
    daemon.record_status_observation(status)
    return status


@app.get("/discover")
async def discover_network_printers(request: Request, x_api_key: Optional[str] = Header(None)):
    _verify_api_key(x_api_key, request)
    candidates = [daemon.printer_client.host or settings.printer.host] if (daemon.printer_client.host or settings.printer.host) else []
    printers = await discover_printers(candidate_hosts=candidates)
    return {"printers": printers}


@app.get("/daemon/state")
async def get_daemon_state(request: Request, x_api_key: Optional[str] = Header(None)):
    _verify_api_key(x_api_key, request)
    return daemon.load_state()


@app.post("/daemon/config")
async def update_daemon_config(req: DaemonConfigRequest, request: Request, x_api_key: Optional[str] = Header(None)):
    _verify_api_key(x_api_key, request)
    state = daemon.update_config(
        printer_host=req.printer_host,
        printer_port=req.printer_port,
        use_tls=req.use_tls,
        inactivity_threshold_days=req.inactivity_threshold_days,
        auto_purge_enabled=req.auto_purge_enabled,
        media_size=req.media_size,
        preferred_format=req.preferred_format,
        media_type=req.media_type,
        ink_profile=req.ink_profile,
    )
    if any(v is not None for v in (req.printer_host, req.printer_port, req.use_tls, req.media_size, req.preferred_format, req.media_type, req.ink_profile)):
        printer_client.configure(
            host=state["printer_host"],
            port=state["printer_port"],
            use_tls=state["printer_use_tls"],
            preferred_media=state["media_size"],
            preferred_format=state.get("preferred_format", "auto"),
            preferred_media_type=state.get("media_type", "auto"),
            preferred_ink_profile=state.get("ink_profile", "auto"),
        )
    return {"status": "ok", "state": state}


@app.post("/check")
async def check_and_purge_dormant(request: Request, force: bool = False, x_api_key: Optional[str] = Header(None)):
    """
    Runs an on-demand channel dormancy audit (ideal for iOS Shortcuts, Tasker, or laptop wake).
    Pass `?force=true` to execute even if background auto_purge_enabled is False.
    """
    _verify_api_key(x_api_key, request)
    if force:
        state = daemon.load_state()
        prev = state.get("auto_purge_enabled", False)
        state["auto_purge_enabled"] = True
        daemon.save_state(state)
        try:
            report = await daemon.evaluate_channels()
        finally:
            cur = daemon.load_state()
            cur["auto_purge_enabled"] = prev
            daemon.save_state(cur)
        return report
    return await daemon.evaluate_channels()


@app.get("/mobile/shortcut-config")
async def mobile_shortcut_config(request: Request, x_api_key: Optional[str] = Header(None)):
    """Returns ready-to-import iOS Apple Shortcuts / Android Tasker webhook endpoints."""
    _verify_api_key(x_api_key, request)
    base_url = str(request.base_url).rstrip("/")
    return {
        "check_dormancy_post": f"{base_url}/check?force=true",
        "purge_cmy_post": f"{base_url}/purge/cmy",
        "purge_k_post": f"{base_url}/purge/k",
        "purge_cmyk_post": f"{base_url}/purge/cmyk",
        "status_get": f"{base_url}/status",
        "required_header": "X-API-Key" if not settings.allow_unauthenticated else None,
    }


@app.post("/daemon/auto-purge")
async def toggle_auto_purge(req: AutoPurgeToggleRequest, request: Request, x_api_key: Optional[str] = Header(None)):
    _verify_api_key(x_api_key, request)
    state = daemon.load_state()
    state["auto_purge_enabled"] = req.enabled
    daemon.save_state(state)
    logger.info(f"User updated auto-purge policy: enabled={req.enabled}")
    return {"status": "ok", "auto_purge_enabled": req.enabled}


@app.get("/daemon/autostart")
async def read_autostart_status(request: Request, x_api_key: Optional[str] = Header(None)):
    _verify_api_key(x_api_key, request)
    from .desktop import get_autostart_status
    return get_autostart_status()


@app.post("/daemon/autostart")
async def update_autostart_status(req: AutoPurgeToggleRequest, request: Request, x_api_key: Optional[str] = Header(None)):
    _verify_api_key(x_api_key, request)
    from .desktop import set_autostart
    return set_autostart(req.enabled)


@app.post("/purge/surgical", response_model=PurgeResponse)
async def trigger_surgical_purge(req: SurgicalPurgeRequest, request: Request, x_api_key: Optional[str] = Header(None)):
    """
    Triggers a surgical single-nozzle resuscitation pass.
    Fires micro-burst acoustic pressure pulses exclusively at the specified nozzle step coordinate.
    """
    _verify_api_key(x_api_key, request)

    if printer_client.is_busy:
        raise HTTPException(status_code=409, detail="A purge print job is already in progress.")

    status = await printer_client.get_status()
    _assert_inkjet_ready(status)

    head_tech = getattr(status, "head_technology", "piezo")
    effective_bursts = min(req.bursts, 3) if head_tech == "thermal" else req.bursts
    doc_format = _select_doc_format(status)
    media = getattr(status, "media_default", None) or "iso_a4_210x297mm"
    endpoint = getattr(status, "endpoint_path", None) or "/ipp/print"
    ch_low = req.channel.lower().strip()
    purge_mode = "k" if ch_low in ("k", "bk", "black") else ("pb_gy" if ch_low in ("pb", "photo_black", "photoblack", "gy", "gray", "grey") else "color")
    negotiated_dpi = printer_client.negotiate_pwg_dpi(getattr(status, "pwg_resolutions_supported", None), preferred_dpi=generator.dpi)
    force_rgb = printer_client.negotiate_pwg_force_rgb(purge_mode, getattr(status, "pwg_document_types_supported", None))
    color_mode = printer_client.negotiate_color_mode(purge_mode, getattr(status, "print_color_modes_supported", None), force_rgb=force_rgb)
    media_type = printer_client.negotiate_media_type(purge_mode, getattr(status, "media_types_supported", None))
    pwg_media_type = media_type or "Stationery"

    use_default_pwg_path = (
        doc_format == "image/pwg-raster"
        and negotiated_dpi == generator.dpi
        and media == generator.media_name
        and not force_rgb
        and not media_type
        and ch_low in ("c", "cyan", "m", "magenta", "y", "yellow", "k", "black")
    )

    used_format = doc_format
    if use_default_pwg_path:
        try:
            pwg_file = await asyncio.to_thread(generator.compile_surgical_pwg, req.channel, req.step, effective_bursts)
        except Exception as e:
            logger.error(f"Surgical pattern compilation failed: {e}")
            raise HTTPException(status_code=500, detail=f"Failed to compile surgical pattern: {e}") from e

        job_res = await printer_client.execute_purge_job(pwg_file, mode=f"surgical_{req.channel}_s{req.step}")
    else:
        gen = generator if (negotiated_dpi == generator.dpi and media == generator.media_name) else PatternGenerator(
            assets_dir=str(generator.assets_dir), dpi=negotiated_dpi, media_name=media
        )
        try:
            payload, effective_bursts = await asyncio.to_thread(
                gen.compile_surgical_payload,
                req.channel,
                req.step,
                bursts=effective_bursts,
                head_technology=head_tech,
                doc_format=doc_format,
                force_rgb=(force_rgb if doc_format in ("image/pwg-raster", "image/urf") else False),
                media_type=pwg_media_type,
            )
        except Exception as e:
            logger.error(f"Surgical pattern compilation failed: {e}")
            raise HTTPException(status_code=500, detail=f"Failed to compile surgical pattern: {e}") from e

        job_res = await printer_client.execute_purge_payload(
            payload=payload,
            doc_format=doc_format,
            mode=f"surgical_{req.channel}_s{req.step}",
            media=media,
            endpoint_path=endpoint,
            color_mode_override=color_mode,
            media_type=media_type,
        )

    if job_res.status == PurgeJobStatus.ERROR:
        gen = generator if (negotiated_dpi == generator.dpi and media == generator.media_name) else PatternGenerator(
            assets_dir=str(generator.assets_dir), dpi=negotiated_dpi, media_name=media
        )
        for fb_fmt in printer_client.get_fallback_formats(doc_format, getattr(status, "supported_formats", None)):
            logger.info(f"Retrying surgical purge with fallback format: {fb_fmt}")
            fb_payload, effective_bursts = await asyncio.to_thread(
                gen.compile_surgical_payload,
                req.channel,
                req.step,
                bursts=effective_bursts,
                head_technology=head_tech,
                doc_format=fb_fmt,
                force_rgb=False,
                media_type=pwg_media_type,
            )
            job_res = await printer_client.execute_purge_payload(
                payload=fb_payload,
                doc_format=fb_fmt,
                mode=f"surgical_{req.channel}_s{req.step}",
                media=media,
                endpoint_path=endpoint,
                color_mode_override=color_mode,
                media_type=media_type,
            )
            used_format = fb_fmt
            if job_res.status != PurgeJobStatus.ERROR:
                break

    if job_res.status == PurgeJobStatus.BUSY:
        raise HTTPException(status_code=409, detail="A purge print job is already in progress.")
    if job_res.status != PurgeJobStatus.ACCEPTED:
        raise HTTPException(status_code=500, detail=f"Surgical print job execution failed: {job_res.message}")

    daemon.record_event(
        "purge", mode=f"surgical_{req.channel}_s{req.step}", source="manual",
        status=job_res.status.value, bursts=effective_bursts,
    )
    return PurgeResponse(
        success=True,
        mode=f"surgical_{req.channel}_{req.step}",
        message=f"Targeted acoustic resuscitation pass dispatched for {req.channel.upper()} nozzle step #{req.step} ({effective_bursts} micro-bursts, {used_format})."
    )


@app.post("/purge/{mode}", response_model=PurgeResponse)
async def trigger_purge(mode: str, request: Request, x_api_key: Optional[str] = Header(None)):
    _verify_api_key(x_api_key, request)

    mode = mode.lower()
    if mode not in ("cmy", "k", "cmyk", "cmyk6", "pb_gy"):
        raise HTTPException(status_code=400, detail="Invalid purge mode. Must be 'cmy', 'k', 'cmyk', 'cmyk6', or 'pb_gy'.")

    if printer_client.is_busy:
        raise HTTPException(status_code=409, detail="A purge print job is already in progress.")

    status = await printer_client.get_status()
    _assert_inkjet_ready(status)

    doc_format = _select_doc_format(status)
    media = getattr(status, "media_default", None) or "iso_a4_210x297mm"
    endpoint = getattr(status, "endpoint_path", None) or "/ipp/print"
    negotiated_dpi = printer_client.negotiate_pwg_dpi(getattr(status, "pwg_resolutions_supported", None), preferred_dpi=generator.dpi)
    force_rgb = printer_client.negotiate_pwg_force_rgb(mode, getattr(status, "pwg_document_types_supported", None))
    color_mode = printer_client.negotiate_color_mode(mode, getattr(status, "print_color_modes_supported", None), force_rgb=force_rgb)
    media_type = printer_client.negotiate_media_type(mode, getattr(status, "media_types_supported", None))
    pwg_media_type = media_type or "Stationery"

    use_default_pwg_path = (
        doc_format == "image/pwg-raster"
        and negotiated_dpi == generator.dpi
        and media == generator.media_name
        and not force_rgb
        and not media_type
        and mode in ("cmy", "k", "cmyk")
    )

    if use_default_pwg_path:
        pwg_file = generator.get_pwg_path(mode)
        if not pwg_file.exists():
            logger.info(f"Compiling missing pattern for mode: {mode}")
            pwg_file = await asyncio.to_thread(generator.compile_pwg, mode)

        job_res = await printer_client.execute_purge_job(pwg_file, mode=mode)
        if job_res.status == PurgeJobStatus.BUSY:
            raise HTTPException(status_code=409, detail="A purge print job is already in progress.")
    else:
        gen = generator if (negotiated_dpi == generator.dpi and media == generator.media_name) else PatternGenerator(
            assets_dir=str(generator.assets_dir), dpi=negotiated_dpi, media_name=media
        )
        payload = await asyncio.to_thread(
            gen.compile_payload,
            mode,
            doc_format=doc_format,
            force_rgb=(force_rgb if doc_format in ("image/pwg-raster", "image/urf") else False),
            media_type=pwg_media_type,
        )
        job_res = await printer_client.execute_purge_payload(
            payload=payload,
            doc_format=doc_format,
            mode=mode,
            media=media,
            endpoint_path=endpoint,
            color_mode_override=color_mode,
            media_type=media_type,
        )
        if job_res.status == PurgeJobStatus.BUSY:
            raise HTTPException(status_code=409, detail="A purge print job is already in progress.")

    if job_res.status == PurgeJobStatus.ERROR:
        gen = generator if (negotiated_dpi == generator.dpi and media == generator.media_name) else PatternGenerator(
            assets_dir=str(generator.assets_dir), dpi=negotiated_dpi, media_name=media
        )
        for fb_fmt in printer_client.get_fallback_formats(doc_format, getattr(status, "supported_formats", None)):
            logger.info(f"Retrying purge '{mode}' with supported fallback format: {fb_fmt}")
            fb_payload = await asyncio.to_thread(
                gen.compile_payload,
                mode,
                doc_format=fb_fmt,
                force_rgb=False,
                media_type=pwg_media_type,
            )
            job_res = await printer_client.execute_purge_payload(
                payload=fb_payload,
                doc_format=fb_fmt,
                mode=mode,
                media=media,
                endpoint_path=endpoint,
                color_mode_override=color_mode,
                media_type=media_type,
            )
            if job_res.status == PurgeJobStatus.BUSY:
                raise HTTPException(status_code=409, detail="A purge print job is already in progress.")
            if job_res.status != PurgeJobStatus.ERROR:
                break

    if job_res.status != PurgeJobStatus.ACCEPTED:
        raise HTTPException(status_code=500, detail=f"IPP print job execution failed: {job_res.message}")

    daemon.record_event(
        "purge", mode=mode, source="manual", status=job_res.status.value,
        ink_ml=await asyncio.to_thread(daemon.estimate_purge_ink_ml, mode),
    )
    return PurgeResponse(
        success=True,
        mode=mode,
        message=f"Targeted purge pattern '{mode.upper()}' successfully dispatched to printer."
    )


@app.post("/scan/nozzle-health")
async def scan_nozzle_sheet(
    request: Request,
    file: Optional[UploadFile] = File(None),
    x_api_key: Optional[str] = Header(None)
):
    """
    Parses an uploaded image or photo of the Nozzle Guardian test printout,
    detects missing steps via color continuity profiling, and returns actionable recommendations.
    """
    _verify_api_key(x_api_key, request)

    if not file:
        raise HTTPException(status_code=400, detail="No image file uploaded.")

    content = await file.read()
    if not content:
        raise HTTPException(status_code=400, detail="Uploaded file is empty.")

    report = await asyncio.to_thread(analyze_nozzle_sheet, content)
    if isinstance(report, dict) and report.get("success", True):
        daemon.record_event(
            "scan",
            health_pct=report.get("overall_health_pct"),
            sheet_mode=report.get("sheet_mode"),
            missing=report.get("missing_rungs") or [],
        )
    return report


@app.get("/history")
async def get_history(request: Request, limit: int = 200, kind: Optional[str] = None, x_api_key: Optional[str] = Header(None)):
    """Returns logged purges, nozzle scans and counter changes (newest last)."""
    _verify_api_key(x_api_key, request)
    return {"events": daemon.load_history(limit=max(1, min(limit, 5000)), kind=kind)}


@app.get("/report")
async def get_report(request: Request, x_api_key: Optional[str] = Header(None)):
    """Aggregated effectiveness report: purges, estimated ink, nozzle-check health trend."""
    _verify_api_key(x_api_key, request)
    return daemon.history_report()


@app.get("/ink/estimate")
async def get_ink_estimate(request: Request, mode: str = "cmyk", x_api_key: Optional[str] = Header(None)):
    """Estimated ink per purge pattern from the rendered raster (see docs/INK_ESTIMATE.md)."""
    _verify_api_key(x_api_key, request)
    mode = mode.lower()
    if mode not in ("cmy", "k", "cmyk"):
        raise HTTPException(status_code=400, detail="mode must be cmy, k or cmyk")
    from .ink_estimate import estimate_ink_ml
    img = await asyncio.to_thread(generator.build_purge_image, mode)
    return {"mode": mode, "dpi": generator.dpi, **estimate_ink_ml(img, generator.dpi)}


LOGO_SVG = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="108" height="108">
  <defs>
    <linearGradient id="shieldSilver" x1="20%" y1="15%" x2="85%" y2="88%">
      <stop offset="0%" stop-color="#F8FAFC"/>
      <stop offset="48%" stop-color="#CBD5E1"/>
      <stop offset="100%" stop-color="#94A3B8"/>
    </linearGradient>
    <linearGradient id="shieldRim" x1="0%" y1="0%" x2="100%" y2="100%">
      <stop offset="0%" stop-color="#F8FAFC"/>
      <stop offset="55%" stop-color="#64748B"/>
      <stop offset="100%" stop-color="#38BDF8"/>
    </linearGradient>
  </defs>
  <rect width="108" height="108" rx="22" fill="#0B1120"/>
  <path d="M54,20 L80,30 V52 C80,69 68,81 54,87 C40,81 28,69 28,52 V30 Z" fill="url(#shieldSilver)" stroke="url(#shieldRim)" stroke-width="2.6" stroke-linejoin="round"/>
  <rect x="36" y="38" width="36" height="5" rx="2.5" fill="#06B6D4"/>
  <rect x="36" y="46.5" width="36" height="5" rx="2.5" fill="#EC4899"/>
  <rect x="36" y="55" width="36" height="5" rx="2.5" fill="#EAB308"/>
  <rect x="40" y="63.5" width="28" height="5" rx="2.5" fill="#0F172A"/>
</svg>"""


@app.get("/logo.svg")
async def pwa_logo_svg():
    """Returns the unified Nozzle Guardian Shield + CMYK SVG logo."""
    return Response(content=LOGO_SVG, media_type="image/svg+xml")


@app.get("/manifest.json")
async def pwa_manifest():
    """Returns standard PWA manifest for Add to Home Screen on mobile/desktop."""
    return JSONResponse(content={
        "name": "Nozzle Guardian",
        "short_name": "NozzleGuardian",
        "start_url": "./",
        "display": "standalone",
        "background_color": "#0b1120",
        "theme_color": "#0b1120",
        "description": "Controllo, telemetria e diagnosi ottica ugelli stampante",
        "icons": [
            {
                "src": "./logo.svg",
                "sizes": "any",
                "type": "image/svg+xml"
            }
        ]
    })


@app.get("/sw.js")
async def pwa_service_worker():
    """Lightweight service worker for standalone PWA capability."""
    return Response(
        content="self.addEventListener('fetch', (e) => {});",
        media_type="application/javascript"
    )


@app.get("/", response_class=HTMLResponse)
@app.get("/ui", response_class=HTMLResponse)
async def web_dashboard(request: Request):
    """Renders the standalone, responsive Nozzle Guardian Web Dashboard.

    The API key is embedded only for trusted callers (loopback, i.e. the desktop
    app, or Home Assistant ingress). Any other LAN client gets an empty token and
    the page asks for the key, keeping it in the browser's localStorage.
    """
    api_token = (settings.api_key or "") if _is_trusted_ui_client(request) else ""
    return HTMLResponse(
        content=HTML_DASHBOARD_TEMPLATE.replace("%%API_KEY%%", api_token),
        headers={"Cache-Control": "no-store", "Referrer-Policy": "no-referrer"},
    )


# The dashboard page lives in templates/dashboard.html; %%API_KEY%% is filled
# in per request (and only for trusted clients, see web_dashboard).
HTML_DASHBOARD_TEMPLATE = (Path(__file__).parent / "templates" / "dashboard.html").read_text(encoding="utf-8")
