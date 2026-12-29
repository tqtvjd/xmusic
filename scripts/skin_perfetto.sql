-- 仅统计调试包的完整应用帧；切片的计数与时长独立统计，不将 GPU 等待归因于烟花。
WITH app AS (SELECT upid FROM process WHERE name='com.xmusic.app.debug'),
frames AS (
  SELECT ts, dur, jank_type LIKE '%App Deadline Missed%' missed
  FROM actual_frame_timeline_slice JOIN app USING(upid)
  WHERE dur>0 AND layer_name LIKE '%MainActivity%'
), stages AS (
  SELECT s.ts, s.dur, s.name
  FROM slice s JOIN thread_track tr ON tr.id=s.track_id JOIN thread USING(utid) JOIN app USING(upid)
  WHERE s.dur>0 AND s.name IN ('Record View#draw()', 'flush commands','Skin.dynamic','Skin.burst','Skin.rise')
), metrics AS (
  SELECT 'FrameTimeline' name, dur, missed FROM frames
  UNION ALL SELECT name, dur, NULL FROM stages
)
SELECT name, count(*) n, round(100.0*avg(missed),2) missed_pct,
  round(percentile(dur,50)/1e6,3) p50_ms, round(percentile(dur,95)/1e6,3) p95_ms
FROM metrics GROUP BY name ORDER BY name;
