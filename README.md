# TrailSense

TrailSense is a Paper plugin that tracks how players actually use a Minecraft world. It records meaningful activity into coarse grid cells, then turns that activity into reports admins can use for world cleanup, active-area review, and future map/export intelligence.

## Phase 1 Features

- Configurable grid-cell activity tracking
- Travel tracking when players enter a new grid cell
- Scheduled dwell sampling
- Build, mine, container, and death activity tracking
- SQLite storage with buffered async flushes
- Admin reports for top areas, current-area inspection, and player activity

## Commands

- `/trailsense top [world] [limit]`
- `/trailsense inspect`
- `/trailsense player <name> [limit]`
- `/trailsense reload`

Alias: `/tsense`

## Build

```shell
mvn package
```

The plugin jar is created at `target/trailsense-0.1.0.jar`.
