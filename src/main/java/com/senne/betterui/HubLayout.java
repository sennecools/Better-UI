package com.senne.betterui;

record HubLayout(Rect panel, Rect viewport, Rect track, int contentWidth) {
    static final int MIN_CONTENT_WIDTH = 204;
    private static final int TRACK_WIDTH = 4;
    private static final int MIN_THUMB = 16;

    record Rect(int x, int y, int width, int height) {
        Rect {
            width = Math.max(0, width);
            height = Math.max(0, height);
        }

        int right() {
            return x + width;
        }

        int bottom() {
            return y + height;
        }

        boolean contains(double px, double py) {
            return px >= x && px < right() && py >= y && py < bottom();
        }

        Rect intersect(Rect other) {
            int left = Math.max(x, other.x);
            int top = Math.max(y, other.y);
            return new Rect(left, top, Math.min(right(), other.right()) - left, Math.min(bottom(), other.bottom()) - top);
        }
    }

    static HubLayout of(int screenWidth, int screenHeight) {
        ModalShell shell = ModalShell.of(screenWidth, screenHeight);
        Rect panel = new Rect(shell.x(), shell.y(), shell.width(), shell.height());
        Rect viewport = shell.content();
        int trackX = viewport.right() + (panel.right() - viewport.right() - TRACK_WIDTH) / 2;
        Rect track = new Rect(trackX, viewport.y(), TRACK_WIDTH, viewport.height());
        return new HubLayout(panel, viewport, track, Math.max(MIN_CONTENT_WIDTH, viewport.width()));
    }

    int originY(double scroll) {
        return viewport.y() - (int) Math.round(scroll);
    }

    Rect toScreen(Rect content, double scroll) {
        return new Rect(viewport.x() + content.x(), originY(scroll) + content.y(), content.width(), content.height()).intersect(viewport);
    }

    int maxScroll(int contentHeight) {
        return Math.max(0, contentHeight - viewport.height());
    }

    double clampScroll(double scroll, int contentHeight) {
        return Math.clamp(scroll, 0.0, (double) maxScroll(contentHeight));
    }

    Rect thumb(double scroll, int contentHeight) {
        int max = maxScroll(contentHeight);
        if (max == 0) {
            return new Rect(track.x(), track.y(), track.width(), 0);
        }
        int height = Math.min(track.height(), Math.max(MIN_THUMB, track.height() * viewport.height() / (viewport.height() + max)));
        int offset = (int) Math.round((track.height() - height) * clampScroll(scroll, contentHeight) / max);
        return new Rect(track.x(), track.y() + offset, track.width(), height);
    }

    double scrollForThumbTop(double thumbTop, int contentHeight) {
        int travel = track.height() - thumb(0, contentHeight).height();
        return travel <= 0 ? 0 : clampScroll((thumbTop - track.y()) * maxScroll(contentHeight) / travel, contentHeight);
    }
}
