# Reading status and automation

Open the library grouping settings and choose **Edit smart rules**. Choose **Smart categories** as the grouping mode to see the resulting tabs. All changes apply to the active profile.

## Existing libraries

A blank configuration uses the five editable starter views with N = 5. If custom rules already exist, **Add missing starter views** keeps the existing rules. To compare a manual category with a starter view, tap its name to select a template. Preview shows how many titles would stay, enter or fall outside the view. Resolve duplicate view names in the text before saving. Cancel discards the draft.

Mapping creates a named predicate. It never moves titles, changes reading progress or infers intent. The original categories remain available under the default grouping. Legacy inline actions are paused. Copy any desired behavior into the separate automation field before saving. Saving removes the old action suffixes. Previous category assignments and update intervals remain unchanged.

## Views

Each line defines an independent view. For example, append the following to the starter views.

```text
Updates = started AND NOT dropped AND ahead >= 1 AND ahead <= 5
Needs review = stale OR unknown
Bookmarked updates = @Updates AND bookmarks > 0
```

The source order determines position. Recognized numbers group duplicate releases within the same labeled season. Unnumbered entries remain distinct. A partial chapter counts as started and remains ahead until completed. Marking all chapters unread resets progress. An empty catalog or a recorded refresh error makes comparisons against ahead unknown, even under NOT. Use the existing series information editor to correct publication status. Selecting the source value clears the correction. Use **Mark dropped** to set reading intent independently.

## Automation

The first matching line for each action wins. Reorder lines to change priority. Prefix a line with # to disable it. References to named views are unavailable here. The preview counts winners against current facts. New-release jobs use the updated facts after synchronization.

```text
refresh deny = dropped
download deny = dropped
download 5 = started AND ahead >= 1 AND ahead <= 5
download deny = always
notify deny = dropped
notify allow = always
# cleanup 3 7 2048 = started
```

Scheduled refresh observes the refresh rules. Manual refresh remains available. Download and notification rules apply when a refresh discovers releases. A download limit covers the first N logical chapters ahead, including those already queued or present. Unmatched actions retain the existing app behavior. Cleanup has no automatic fallback.

Uncommenting the last line and separately enabling cleanup would keep the latest three downloaded chapters per series, checking for read downloads older than seven days when free space falls below 2048 MiB. Zero in the last position removes the free-space condition. If the storage provider cannot report space, a storage-dependent rule skips removal. Cleanup skips open reader sessions, local sources, ambiguous file matches, protected categories, unread or bookmarked chapters, queued downloads and missing read times. Preview before saving. Include app preferences along with manga, chapters, history and custom information in backups.
