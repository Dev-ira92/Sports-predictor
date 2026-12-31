# Sports Predictor (personal)

1. Upload all files to a new GitHub repo (keep the .github folder).
2. Actions > update > Run workflow, days = 120 (first run).
3. Result: docs/data.json

Volleyball seed ratings come from volley_predictor (used with permission). Elo idea as in predict-main (MIT).


## Accuracy upgrade (v4)

- Basketball competitions now use separate rating pools: NBA, WNBA, NBL, NCAA men's and NCAA women's. Historical ratings that mixed these competitions are rebuilt on the next update run.
- Soccer uses a three-outcome Elo/Davidson probability model (home/draw/away); its rating updates use the matching expected score.
- Completed predictions accumulate accuracy, multiclass Brier score and log loss in `docs/stats.json`. Lower Brier and log-loss values are better; accuracy alone is not a sufficient quality measure.
- Run the local checks with `python -m unittest discover -s scripts -p 'test_*.py' -v`.
- The first update after this model change rebuilds up to 365 days of ratings. It may take substantially longer than the daily update because it re-reads historical scoreboards.

Model probabilities are estimates, not guarantees. They should be evaluated on a sufficiently large, time-separated historical sample before being described as calibrated or highly accurate.


## Accuracy upgrade (v5)

- Completed predictions are now summarized globally, by sport, and by league.
- Confidence calibration is tracked in seven probability bands from below 40% through 90–100%. Each band stores sample count, mean predicted confidence, and observed hit rate.
- Legacy away-side probabilities are oriented correctly before Brier/log-loss scoring. Old two-way predictions that ended in a soccer draw are excluded from proper-score and calibration sums because their draw probability cannot be recovered.
- The Android settings page displays calibration bands when enough new-format records are available.
- Calibration is descriptive, not a promise of future accuracy; small samples should not be interpreted as reliable.


## Accuracy upgrade (v6)

- Recent form is tracked separately for every sport and competition pool, using each team's last 10 completed results. Soccer draws count as half a point; other supported sports use win/loss outcomes.
- Recent-form influence is deliberately capped and shrunk when fewer than five recent results are available. It adjusts the Elo rating before calculating the next match probabilities; it does not replace Elo.
- The updater reconstructs recent form from up to 365 days of scoreboards on the first v6 run while retaining valid v4/v5 Elo ratings where possible. Older v3 state is rebuilt because its basketball pools were mixed.
- Upcoming match JSON now includes `home_form`, `away_form`, and each team's available form sample size. The Android match card displays these as a secondary signal.
- Twelve unit tests cover probability calculations, score metrics, recent-form deduplication, sport isolation and small-sample shrinkage.
- Recent form is an experimental feature. Its effect must be evaluated with time-separated backtests before claiming it improves predictive accuracy.

## Data integrity upgrade (v7)

- ESPN competitions repeated inside event groupings are deduplicated before processing, preventing repeated fixture handling.
- A completed soccer event is only recorded as a draw when the source provides an actual tied score. A completed event without a winner or usable score is left unscored instead of being fabricated as a draw.
- Cancelled, postponed, suspended, abandoned and delayed fixtures are excluded from result updates.
- Numeric final scores are retained for all supported ESPN sports. The last-10 form records can now include each team's scored and conceded values; existing records can be enriched when score data later becomes available.
- The updater retries transient HTTP errors (including rate limits) with bounded exponential backoff and honors numeric `Retry-After` values. HTTP 404 is treated as an unavailable date/endpoint rather than a service outage.
- Upcoming match data exposes available scored/conceded averages and sample sizes. These are descriptive inputs for the next sport-specific modeling stage; **they are not yet used to alter probabilities**.
- Android now parses timestamp offsets more robustly and includes draw probability when determining the strongest soccer outcome.
- Validation: 19 Python unit tests pass. Android APK compilation and live ESPN/API behavior have not been verified in this environment.

## Accuracy upgrade V6 — soccer goal model

Soccer predictions now blend the existing Elo/Davidson probabilities with a
score-based Poisson model using a Dixon-Coles low-score correction. Expected
goals are estimated from each team's recent goals-for/goals-against history,
with conservative priors and shrinkage for small samples. The goal-model weight
ramps up only when both teams have at least several scored matches; without
score history the predictor falls back to Elo. This is a model upgrade, not a
claim of measured accuracy improvement: run chronological out-of-sample
backtests and calibration checks before treating it as better.


## Accuracy upgrade V7 — basketball points model

- NBA, WNBA, NBL, NCAA men's and NCAA women's predictions now blend Elo with a points-for/points-against model.
- Expected points are estimated from each team's recent scored and conceded averages, with separate conservative scoring priors per competition family and shrinkage for small samples.
- The expected point margin is converted to a win probability with a logistic curve, then blended with Elo. The score-model weight increases only when both teams have a usable recent score sample.
- Upcoming JSON includes expected home/away points, expected point margin, model weight and a model identifier for basketball fixtures.
- This is an experimental baseline. It does not yet adjust for pace, injuries, player availability, rest/travel, or opponent strength beyond recent points allowed. No real-world accuracy gain is claimed without chronological out-of-sample backtesting.
- Validation: 26 Python unit tests pass. Android APK compilation and live ESPN/API behavior have not been verified.


## Accuracy upgrade V8 — tennis tour form model

- ATP and WTA keep separate Elo tables and separate recent-form histories.
- Tennis probabilities blend tour-specific Elo with a recency-weighted recent win-rate comparison when both players have enough recorded matches.
- The form contribution is capped at 20% and shrinks to zero when the shared sample is absent.
- Court surface is not guessed: the currently parsed ESPN feed does not provide a consistently normalized surface field, so no surface-specific adjustment is claimed. Serve/return statistics are also not available in the current ingestion schema.
- Validation: 29 Python unit tests pass. No live-feed validation, chronological backtest, or Android APK build has been run.


## Accuracy upgrade V8 — volleyball model

- Men's and women's volleyball keep separate team form histories.
- The probability model blends Elo with recent aggregate match-score differential, using conservative shrinkage and a capped weight.
- Expected aggregate match scores and the score-model weight are published for upcoming volleyball events.
- Important data limitation: the current TheSportsDB feed supplies aggregate event scores in this integration, not a dependable set-by-set sequence. The model does not claim to forecast individual set scores or first-set outcomes.
- This is an experimental baseline. No accuracy gain is claimed without chronological out-of-sample backtesting.
- Validation: Python unit tests cover Elo fallback, score-driven adjustment, normalized probabilities, and men's/women's separation. Android APK build and live provider behavior are not verified.


## Accuracy upgrade V9 — NHL final-goals model

- NHL predictions now blend the existing NHL Elo ratings with a separate hockey goals-for/goals-against model. The score model uses both the last five and last ten recorded games, with extra weight on the most recent five and shrinkage toward a conservative 3.0-goal prior when samples are small.
- Upcoming NHL events expose expected home/away final goals, the score-model weight, and an explicit probability-type marker.
- Important source limitation: the current ESPN ingestion stores competitor final scores, which may include overtime or shootout. It does not reliably preserve regulation-only scores in this pipeline. Therefore this version does **not** publish home/draw/away regulation probabilities. It estimates the eventual winner using a Poisson final-score approximation, splitting tied score mass evenly as a neutral overtime/shootout approximation.
- Goalie-specific adjustments are not included because dependable goalie performance and confirmed-starter data are not present in the current ingestion schema.
- This is an experimental baseline, not a measured accuracy gain. A chronological out-of-sample backtest and calibration review are still required. Android APK compilation and live ESPN behavior have not been verified.


## Accuracy upgrade V10 — MLB final-runs model

- MLB predictions now blend the existing Elo ratings with a separate runs-for/runs-allowed model.
- The run model uses each team's last five and last ten recorded games, weights the most recent five more heavily, and shrinks small samples toward a neutral 4.5-runs prior.
- Upcoming MLB events expose expected home/away final runs and the score-model weight.
- The current ingestion stores final competitor scores, which may include extra innings. The model therefore estimates the eventual winner from final-run rates and splits tied score probability evenly as a neutral extra-innings approximation. It does not publish regulation-only probabilities.
- Confirmed starting-pitcher quality, bullpen availability, handedness splits, park factors, weather, and lineup data are not integrated because those fields are not currently available in the ingestion pipeline. No pitcher-specific adjustment is claimed.
- This is an experimental baseline, not a measured accuracy gain. Chronological out-of-sample backtesting and calibration are still required. Android APK compilation and live provider behavior have not been verified.


## Accuracy upgrade V11 — NFL final-points model

- NFL predictions now blend the existing NFL Elo ratings with a points-for/points-allowed model.
- Expected final points use each team's last five and last ten games, emphasize the latest five, and shrink small samples toward a 22.5-point prior.
- A logistic expected-margin conversion estimates the home win probability; the score contribution is capped and grows with the shared sample size.
- Upcoming NFL events expose expected home/away final points, expected margin, model weight, and probability-type metadata.
- ESPN's current ingestion provides final scores but does not preserve reliable regulation-only point splits here; predictions are therefore eventual-winner estimates using feed final scores, not regulation-only probabilities. Player availability, injuries, starting quarterback confirmation, weather, travel/rest and play-by-play efficiency are not integrated.
- This is an experimental baseline. No accuracy improvement is claimed without chronological out-of-sample backtesting. Android APK compilation and live ESPN behavior have not been verified.

## Accuracy upgrade V12 — chronological evaluation harness

- Added `scripts/backtest.py`, a reproducible walk-forward evaluator for completed-match JSON or CSV datasets.
- Each match is forecast **before** its result updates Elo or recent-form history, preventing target-result leakage into that match's prediction.
- Reports the current blended model beside a pure Elo baseline, overall and per sport: accuracy, multiclass/binary Brier score, log loss, and 10-bin expected calibration error (ECE).
- Soccer draws are evaluated as a genuine third outcome. Tied final scores for binary sports are excluded rather than incorrectly assigned to the away side.
- Early matches are treated as warm-up until both teams meet the configured minimum prior-game count. The default is five.
- Run with `python scripts/backtest.py completed_matches.json --output backtest-report.json` or pass a CSV with columns `date,sport,home,away,home_score,away_score`.
- The input must contain completed historical matches in chronological order (the script sorts by date). Use final-score fields only where their semantics match the target market; NHL/MLB/NFL final scores can include overtime or extra innings as noted in prior sections.
- No historical event archive with full match-by-match score history is bundled in this repository, so **V12 does not claim a measured accuracy gain**. Supply a sufficiently large historical dataset to obtain meaningful metrics and compare the blended model against Elo.
- Validation: 49 Python tests pass; `py_compile` passes. APK compilation and live feed behavior remain unverified.

## V13: online probability calibration

- Each sport maintains its own bounded history of previously issued **raw** probability vectors and completed outcomes.
- Temperature scaling is fitted only from earlier observations. It is held back until at least 80 valid prior forecasts exist.
- The most recent 25% of the available calibration history is used as a validation window. Calibration is applied only when it improves validation log loss by more than 0.002; otherwise the original probabilities are retained.
- Calibrated probabilities are used for the upcoming event display and saved prediction scoring. Raw probabilities are retained separately so later calibration never trains on already-calibrated values.
- The chronological backtest reports raw model, calibrated model, and Elo baseline separately, overall and per sport. The legacy `model` report key remains an alias for raw model metrics.
- Calibration is not evidence of improved predictive accuracy by itself. It requires a large, representative, chronological history and should be checked against the raw model and Elo baseline.

### Version history
- **V13** adds independent online temperature calibration per sport and expands walk-forward reporting to compare raw, calibrated, and Elo probabilities.


## V14 — Android UI/UX refresh

- بازطراحی هدر برنامه با هویت بصری Sports Predictor و دسترسی واضح‌تر به تازه‌سازی داده‌ها.
- بازطراحی کارت مسابقه با سلسله‌مراتب بصری روشن‌تر، نمایش جداگانه لیگ و زمان، و نوارهای احتمال خواناتر.
- بهبود چیپ‌های انتخاب رشته، فیلترها و حالت انتخاب‌شده برای استفاده راحت‌تر روی موبایل.
- بهبود کادر جست‌وجو و بخش تنظیمات؛ انتخاب پوسته در چهار تم تیره «استادیوم»، «شب آبی»، «زمردی» و «طلایی».
- حفظ منطق داده، فیلترها، خروجی TXT، تنظیم منطقه زمانی و آمار مدل بدون تغییر در الگوریتم پیش‌بینی.
- نسخه Android به 1.4.0 (versionCode 14) ارتقا یافت.

اعتبارسنجی این نسخه: `python -m py_compile scripts/*.py` و ۵۳ تست Python موفق. ساخت APK اندروید در این محیط اجرا نشده است؛ بنابراین برای تأیید نهایی کامپایل UI باید workflow اندروید اجرا شود.

## Competition coverage and classification upgrade (v14)

- The Android app no longer drops NCAA women's matches; men's and women's college basketball remain separate competition pools.
- Competition filters are hierarchical and independent: sport, gender, competition group, country, and league.
- Gender and competition group labels are inferred conservatively from source sport/league metadata. Unknown values remain visible under `Open / Unspecified` or `Other / Unclassified` rather than being silently removed.
- Soccer metadata enrichment now attempts conservative country inference for competitions returned by ESPN's broad `soccer/all` feed, without making additional network requests. Ambiguous competition names are left with an unknown country instead of being assigned a potentially incorrect one.
- The current `soccer/all` feed can return competitions beyond the explicit 25-entry country map. The actual live coverage still depends on what ESPN returns; no fixed 300-league coverage is claimed.
- Validation: Python unit tests cover country inference and unknown-label handling. Android APK compilation must be run in GitHub Actions or an Android/Gradle environment before release.


## Competition discovery and filters (V15)

- Soccer competition metadata is discovered from ESPN's public league dropdown at runtime; the project no longer depends only on the small hand-maintained 25-league country table.
- The workflow writes a reviewable snapshot to `docs/leagues.json` and enriches match rows with `league_id`, country, competition name, competition type, and gender metadata.
- Existing ESPN `soccer/all` event ingestion is retained; discovery does not issue one scoreboard request per league. It adds one catalogue request per update run.
- The Android filters are ordered as Sport → Country → Gender → Competition type → League, and classification uses explicit metadata when available with conservative fallback rules.
- Unknown country or competition classifications remain unknown instead of being assigned a guessed country.
- The catalogue is a list of ESPN-supported soccer competitions, not a guarantee that every competition has fixtures or historical data available at every date.


### V16 — Multi-sport competition registry

The competition registry now attempts ESPN's public league-dropdown endpoint for the six sports currently ingested from ESPN (soccer, basketball, tennis, ice hockey, baseball and American football). Successful responses are stored with their sport identifier and marked as verified. If a sport's catalogue endpoint is unavailable or empty, the workflow records that discovery status and retains only the explicitly configured active feed paths as unverified candidates; it does not pretend those fallback entries were discovered.

The event pipeline now preserves ESPN season/league slugs for non-soccer sports as well as soccer. The metadata enrichment step adds stable league IDs and sport-aware competition labels to the stored match and history rows. This registry improves classification and future filtering, but it does not automatically ingest every league returned by ESPN: scoreboard ingestion remains limited to the explicit paths in `scripts/update.py` until each additional feed is validated for event coverage, historical results and model suitability.

## Historical results archive and walk-forward validation (V17)

- Completed feed results are appended to `docs/results.json`, deduplicated by provider event ID and kept independently from the upcoming-fixtures list.
- Already-graded rows in `docs/history.json` are migrated into the archive with deterministic IDs. Their recorded outcome is preserved; scores are intentionally left absent when the source did not store them.
- `docs/backtest.json` is rebuilt on every update using a chronological walk-forward evaluation. The model predicts before each result updates ratings and recent form.
- To bootstrap a larger archive, run the GitHub Actions **update** workflow manually with `days=30` (or a smaller value first if the public feeds rate-limit). Regular scheduled runs continue the rolling archive with a short lookback.
- ESPN's public scoreboard is undocumented and may change or truncate results. The ingestion path uses individual calendar dates rather than multi-day `dates` ranges, and the archive only stores completed events with a known outcome.
- A history-derived row may not contain numeric scores. It is valid for result-only Elo evaluation, but it does not contribute to score-based form features. The report's sample size and per-sport coverage must be considered before comparing model quality.
