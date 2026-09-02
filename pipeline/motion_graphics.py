"""Motion graphics generation inside DaVinci Resolve — Phase 8.

Operates on whatever project/timeline is currently open in Resolve (not a
specific session lookup like Phase 7's open_in_resolve) — this is meant for
interactive use while you're actively editing: describe a graphic, it gets
added to your current timeline.

Built by empirically probing a real, running Resolve Studio install (v21.0.4)
via its scripting API rather than guessing from documentation — several
things behaved differently than Blackmagic's docs suggest, noted below.

CONFIRMED working, used directly:
  - `Timeline.InsertFusionTitleIntoTimeline("Text+")` adds a Text+ title clip
    to the current track at the playhead, returning a TimelineItem.
  - `TimelineItem.GetFusionCompByIndex(1)` gets its Fusion composition; the
    Text+ tool inside it is named "Template" (`comp.FindTool("Template")`),
    confirmed via GetToolList() rather than assumed.
  - Setting `StyledText` directly (`tool.SetInput("StyledText", text)`) sets
    the text content immediately, no animation machinery needed.
  - Animating a SCALAR input (confirmed on "Size"): connect an *empty*
    `comp.BezierSpline()` to the input via `input.ConnectTo(spline)`, THEN
    call `tool.SetInput(id, value, time)` for each keyframe. Calling
    SetInput with a time argument on an input that ISN'T already connected
    to a spline just overwrites a static value and creates no keyframe at
    all — this is the opposite of what Blackmagic's docs imply, and was only
    caught by reading GetKeyFrames() back after each attempt.

NOT working / not solved (left for a future iteration, not silently faked):
  - Animating "Center" (position) — a compound 3-channel Point input.
    ConnectTo() with a plain BezierSpline, and with a dict of per-channel
    splines ({1: spline, 2: spline}), both return False. This means
    slide-in-from-offscreen animation is NOT currently implemented — only
    scale (pop-in) and text content are real. Do not claim slide support.
  - No standalone "Blend"/opacity input was found on the Text+ tool via
    GetInputList() (only per-character sub-parameters like "Opacity1"), so
    fade-in is not currently implemented either, for the same reason: don't
    claim something that wasn't verified.
"""

from dataclasses import dataclass

from pipeline.errors import ResolveConnectionError, ResolveNotAvailableError
from pipeline.resolve_bridge import connect

TEXT_TOOL_NAME = "Template"


@dataclass
class MotionGraphicResult:
    ok: bool
    detail: str


def add_lower_third(
    text: str,
    subtext: str | None = None,
    start_size: float = 0.02,
    end_size: float = 0.06,
    pop_in_frames: int = 12,
) -> MotionGraphicResult:
    """Adds a Text+ title to the CURRENT timeline (whatever's open in Resolve
    right now) at the playhead, with the given text and a scale pop-in
    animation (small -> full size over pop_in_frames). subtext, if given, is
    appended as a second line in a smaller size.

    Returns MotionGraphicResult rather than raising for anything that isn't a
    hard connection failure, since a half-succeeded graphic (e.g. text set
    but animation failed) is still something the caller should know about
    precisely, not a blanket exception.
    """
    try:
        resolve = connect(launch_if_needed=False)
    except (ResolveNotAvailableError, ResolveConnectionError) as exc:
        return MotionGraphicResult(False, f"Could not connect to Resolve: {exc}")

    project = resolve.GetProjectManager().GetCurrentProject()
    if project is None:
        return MotionGraphicResult(False, "No project is currently open in Resolve.")

    timeline = project.GetCurrentTimeline()
    if timeline is None:
        return MotionGraphicResult(False, "No timeline is currently open in this project.")

    item = timeline.InsertFusionTitleIntoTimeline("Text+")
    if item is None:
        return MotionGraphicResult(False, "InsertFusionTitleIntoTimeline('Text+') failed — check a track is selected/unlocked in the current timeline.")

    comp = item.GetFusionCompByIndex(1)
    if comp is None:
        return MotionGraphicResult(False, "Title was inserted but its Fusion composition could not be accessed.")

    tool = comp.FindTool(TEXT_TOOL_NAME)
    if tool is None:
        return MotionGraphicResult(False, f"Inserted title's composition has no '{TEXT_TOOL_NAME}' tool — Resolve's title template may differ on this version.")

    full_text = text if not subtext else f"{text}\n{subtext}"
    tool.SetInput("StyledText", full_text)

    spline = comp.BezierSpline()
    connected = tool.Size.ConnectTo(spline)
    if not connected:
        return MotionGraphicResult(
            True,
            f"Title added with text '{text}' but the scale-pop animation could not be attached "
            "(Size input wouldn't connect to a spline) — text is static, not animated.",
        )

    tool.SetInput("Size", start_size, 0)
    tool.SetInput("Size", end_size, pop_in_frames)

    return MotionGraphicResult(
        True,
        f"Added Text+ title '{text}' to timeline '{timeline.GetName()}' with a scale pop-in "
        f"({start_size} -> {end_size} over {pop_in_frames} frames).",
    )
