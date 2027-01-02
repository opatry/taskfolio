# Sync checklist

Status of each scenario, checked on 2026-12-31. Scenarios marked "(fixed)" were broken and have been fixed since.

- `[x]` works, covered by a test
- `[ ]` broken, reproduced by a test
- `[~]` broken or risky from reading the code, not reproduced
- `[?]` expected result depends on a decision (D1-D4) or on unverified Google behaviour (G1-G12)

The ID in backticks is written above the matching test:
`TaskRepository{RemoteChanges,OnlineChanges,OfflineChanges,Conflict,Concurrency}SyncTest` and `TaskListsViewModelAutoRefreshTest`. How local changes are kept and sent is in `PendingChangesSyncTest`, `LostResponseSyncTest`, `SetAsideChangesSyncTest` and `QuotaSyncTest`. What is fetched is in `ChangedTaskListsSyncTest` and `ParallelFetchSyncTest`. Tokens are in `StoredTokenAuthProviderTest`.
Tests of known bugs pass today: they expect the current wrong state (`currently = ...`) and fail once the bug is fixed, so that the marker gets removed.
They use a fake backend (`InMemoryGoogleTasks`), **not** the real Google Tasks API.
"Offline" means: sync, lose network, act, get network back, sync 3 times.

## 1. Remote change, then sync

- [x] New list, task, subtask
- [x] `r01` List renamed
- [x] `r02` List deleted.
  - [x] its task rows stayed in the database for ever (no foreign key), only hidden (fixed, leftovers are removed at next sync)
- [x] `r03` Task deleted
- [x] `r04` Parent task deleted, with its subtasks
- [x] `r05` Task indented
- [x] `r06` Task unindented
- [x] `r11` Parent task completed, with its subtasks
- [x] `r12` Task reopened, hidden or not
- [x] `r13` Subtask reopened under a completed parent, hidden or not
- [x] `r14` Task reordered
- [x] `r07` Task moved to another list
  - [x] `r10` the local id is kept, so the selection and the open editor stay on the task (fixed)
- [x] `r08` Subtask listed before its parent is visible after one sync (fixed)
- [x] `r09` Listing one task list fails: the others are still synced (fixed)
- [x] `r15` More than 100 tasks (pagination)
- [?] Completed tasks cleared (G7)
- [?] Task assigned from Docs or Chat: not requested today (`showAssigned = false`)

## 2. Local change while online

- [x] `o01` Create task
- [x] `o02` Create subtask
- [x] `m01` Create subtask when its parent isn't synced yet (fixed)
- [x] `o11` Rename list
- [x] `o12` Edit subtask
- [x] `o14` Complete a parent: its subtasks are completed too ([#175](https://github.com/opatry/taskfolio/issues/175)) (fixed)
- [x] `o03` Indent
- [x] `o04` Create a task, then indent another one under it
- [x] `o05` Unindent
- [x] `o06` Move to top
- [x] `o07` Move task to another list
- [x] `o08` Move subtask to another list
- [x] `o09` Move parent to another list, with its subtasks
- [x] `o13` Move to a new list
- [x] `o10` Delete parent, with its subtasks
- [x] Indent after a completed task: goes under the previous remaining task, Google used to complete it (fixed)
- [x] Indent a task with only completed subtasks: refused, as with other subtasks (fixed)
- [~] Delete the default list: Google refuses it, so the list comes back. `isDefault` is guessed from the id length ([#196](https://github.com/opatry/taskfolio/issues/196))

`[x]` here means correct once synced. Some of these are briefly wrong on screen, see section 4.

## 3. Local change while offline, then sync

Each change is recorded in the `pending_change` table, then sent in order. Remote data only replaces local data once nothing is left to send.

- [x] Create a list; create one task
- [x] `f01` Create a list with tasks and subtasks: hierarchy and order are kept (fixed)
- [x] `f02` Create several tasks: order is kept (fixed)
- [x] `f03` Create subtask under a synced parent (fixed)
- [x] `v05` Create parent and subtask, delete the parent: both are deleted (fixed)
- [x] `f04` Rename list (fixed)
- [x] `f05` Edit task (title, notes, due date) (fixed)
- [x] `f06` Complete task (fixed)
- [x] `f07` Delete task (fixed)
- [x] `f08` Delete list (fixed), its tasks are also removed from the local database (fixed)
- [x] `f14` Clear completed tasks (fixed)
- [x] `f09` Indent (fixed)
- [x] `f10` Unindent (fixed)
- [x] `f11` Move to top (fixed)
- [x] `f12` Move to another list (fixed)
- [x] `f13` Move to a new list (fixed)
- [x] `f15` Edit then move a task (fixed)
- [x] `f16` Create then delete a task: nothing is sent
- [x] `f17` Create then complete a task
- [x] Restart the app before being back online
- [x] Many changes on the same items: 200 random sequences of up to 15 changes give the same state on both sides, also when responses are lost or the server fails randomly
- [x] Local-only tasks and lists from before the update are sent, with hierarchy and completion
- [x] Database migrations from version 3 to 6 keep existing data and pending changes

## 4. Local state before any sync

- [x] `v01` Unindent: task stays visible (fixed)
- [x] `v02` Move subtask to another list: becomes a visible top-level task (fixed)
- [x] `v03` Move parent to another list: subtasks follow (fixed)
- [x] `v04` Move to another list: destination positions are shifted (fixed)
- [x] `v06` Uncomplete: a hidden task goes to the top, other tasks keep their position, as in Google (G7) (fixed)
- [x] `v07` Uncomplete two tasks, then delete one: no crash (fixed)

## 5. Timing and concurrency

- [x] `x01` Sync runs while a creation is in flight (fixed)
- [x] `x02` Edit a task while its creation is in flight (fixed)
- [x] `x03` Create a task while a sync is listing (fixed)
- [x] `x04` Two syncs at the same time (fixed)
- [x] `a01` Window loses then regains focus: a single refresh loop (fixed)
- [x] `x05` Creation reaches Google but the response is lost: the created task or list is recognised by its content (fixed)
  - accepted side effect: if another device creates an identical task (title, notes, date, parent) during such a failure, both become one
- [~] App killed in the middle of an action: local data and the recorded change are now saved together, not covered by a test. A restart right after a creation reached Google is covered by `x05`

## 6. Conflicts (both sides changed)

- [x] `c04` Same task edited on both sides, remote is newer: remote wins
- [x] `c03` Same task edited on both sides, local is newer: local wins (fixed)
- [x] `c02` Task created locally in a list deleted remotely: goes to the default list (fixed)
- [x] `c01` Subtask created locally, parent deleted remotely: kept as top-level (D2)
- [x] List renamed on both sides: most recent wins
- [x] Moved locally, edited remotely: both kept
- [x] Completed on one side, edited on the other: both kept
- [x] Edited locally, deleted remotely: stays deleted (D2)
- [x] Indented locally under a task deleted remotely: becomes top-level
- [x] Different fields edited on each side (D1): title, notes and due date count as one, the most recent edit wins
- [x] Edited locally, moved to another list remotely: both kept (fixed)
- [x] Deleted locally, edited remotely: stays deleted (D2)
- [x] Parent deleted locally, subtask created remotely: both deleted (D2)
- [x] List deleted locally, task created in it remotely: both deleted (D2)
- [x] Indented locally under a task completed remotely: completed too. Moved to another list remotely: becomes top-level. Indented remotely: nested one level deeper (G5, G6), then the app hides the list, see below
- [x] Moved locally to a list deleted remotely: stays in its initial list (D2)
- [ ] Moved to different lists on each side (D1): the local move always wins, even when the remote one is more recent. Google doesn't date moves: the task date also changes with an edit, or a move of its parent
- [x] Reordered on both sides: different tasks are both reordered; for the same task the local order wins, Google doesn't date it (G8)
- [x] Parent completed on one side, subtask added on the other: subtask is completed (G5)
- [x] Parent completed on one side, subtask uncompleted on the other: subtask becomes top-level, as Google does (G3)
- [x] Deleted on both sides (task or list): nothing more happens (G9)

## 7. Errors, account, quota

- [x] No network, 401, 403 (quota), 429, 5xx: changes are kept and sent later
- [x] Refused creation, edit or list rename (400, 403 `forbidden`, title too long): the user is told, the text is kept locally and sent once fixed (`forbidden` being final is an assumption)
- [x] Other refused changes (400, 403 `forbidden`): the user is told, the change is undone
- [x] 404, deleted elsewhere: the change is dropped silently, deletion wins
- [x] An error which doesn't go away (5xx) on one change: set aside after 3 failures, tried again after 1 to 10 minutes, the user is told once. Other changes and remote changes are still synced, except changes relying on it (fixed)
- [x] Too many requests (429, 403 quota): nothing is requested for 1, 2, 5 then 10 minutes (fixed)
- [x] Google's errors with extra fields (`status`, `details`) are understood; they used to be handled as server failures (fixed)
- [x] Token refresh refused, or signed out: a creation isn't considered as possibly received by Google (fixed)
- [x] Signed out: the previous account's token isn't used anymore. It was kept in memory until the app was closed, even after signing in with another account (fixed)
- [x] The account never changes in the middle of a sync (fixed)
- [x] Client secret and tokens aren't part of errors and logs anymore (fixed)
- [~] Signing in while the user profile can't be read: account is unknown, changes of the previous one are sent to it
- [x] Sign out with unsent changes: confirmation asked, then they are discarded (D3) (fixed)
- [x] Sign in with another account after an expired session: unsent changes are discarded (D3) (fixed)
- [x] Changes made while signed out, then sign in with another account: new tasks and lists are sent to it (default list if theirs belongs to the previous account), changes to existing data of the previous account are dropped (decided 2026-12-31) (fixed)
- [x] Sign out, then sign in with the same account: checked by hand on desktop with Google on 2026-12-31, no duplicates
- [x] Android with a real account: sign-in, then offline creation, renaming and completion checked by hand on Pixel 10a with Google on 2026-12-31, both sides identical
- [ ] Three levels of tasks (made elsewhere, Google accepts it): the app hides the whole list and only offers to delete it, "Update list" is disabled ([#151](https://github.com/opatry/taskfolio/issues/151), [#267](https://github.com/opatry/taskfolio/issues/267))
- [~] Signed out: remote calls are still attempted ([#157](https://github.com/opatry/taskfolio/issues/157))
- [x] Request volume: every 30 s, only task lists are fetched, then tasks of the open list and of lists whose ETag changed. With 12 lists that's about 240 requests/hour instead of 4,700 (Google's default is 50,000/day for the whole project, all users included)
- [x] Everything is fetched at startup, when coming back to the app (once a minute at most, a menu also counts as leaving it), and with pull to refresh (touch only, not with a mouse)
- [x] Tasks of 4 lists at most are downloaded at once, those without any local task first. A 429 gives up the remaining ones and counts as a single failure (Google's limit on simultaneous requests is unknown)
- [x] The refresh indicator ends once no list is missing its tasks, lists which already have some are then updated silently
- [~] Title, notes or due date edited remotely in a list which isn't open: seen once the list is opened, changed otherwise, or at the next full sync (Google doesn't tell)

## Decisions

- **D1, conflicts.** Proposed: most recent change wins, decided separately for content (title, notes, due date), completion and placement (list, parent, order). A rename here and a move there are then both kept.
- **D2, deletion.** Proposed: deletion wins over edits, but something created and never synced is never dropped. An orphan subtask becomes top-level; a task whose list is gone goes to the default list.
- **D3, account change.** Proposed: warn on sign-out when changes are pending, and never push them to another account.
- **D4, clear completed.** Today the app deletes the tasks one by one. Google's `clear` only hides them. Proposed: keep deleting.

## Google Tasks behaviour

Documented by Google:

- `parent`, `position`, `updated` and `hidden` are read-only: placement only changes through `insert` and `move` parameters.
- `insert` and `move` without `previous` put the task first among its siblings.
- `due` only keeps the date. The default list can't be deleted.
- A task that is completed and hidden can't be nested and can only be at position 0. A hidden task can't be a parent or a `previous`.
- Repeating tasks can't change list. Repeating and assigned tasks can't have or be subtasks.

Not documented, to verify on a throwaway account. "Reported" means other sync projects say they tested it live:

- **G1** Deleting a parent deletes its subtasks (reported by 2 projects)
- **G2** Completing a parent completes its subtasks (reported, but contradicted by another source)
- **G3** Reopening a parent doesn't reopen its subtasks; a subtask can't be reopened under a completed parent (reported)
- **G4** Moving a parent to another list carries its subtasks and keeps ids; the source list gets no deletion marker (reported)
- **G5** `insert` or `move` under a deleted or completed parent: error code?
- **G6** Nesting deeper than one level: refused or flattened?
- **G7** How uncompleting, and uncompleting a hidden task, changes `position`
- **G8** Reordering doesn't change the task's `updated` (reported). If true, `updatedMin` misses reorders ([#255](https://github.com/opatry/taskfolio/issues/255))
- **G9** Deleting a task twice: success or 404?
- **G10** How long deleted tasks are returned by `showDeleted`
- **G11** Is `If-Match` honoured on update? (would help detect conflicts)
- **G12** Does `update` really ignore read-only fields sent by the app?

### How to verify them

Two tools, on a **throwaway account**:

- **MCP**: Google's Tasks MCP server, `https://tasksmcp.googleapis.com/mcp/v1`. The `/mcp/v1self` variant has no `delete_task`, which G1 needs.
- **Script**: `tools/check_google_tasks_api.py`, direct calls to the REST API, the one Taskfolio uses. It compares each answer with what the fake assumes. Run twice on 2026-12-30: the fake now follows all its answers.

Limits of the MCP server, from its reference:

- No tool can create a subtask or change a task's parent: subtasks must be created by hand in the Google Tasks app.
- No tool to clear completed tasks or delete a list: clean up by hand.
- `parentTaskId` and `position` are only returned by `list_tasks` and `move_task`, and never for completed or deleted tasks. `position` is a number, not the REST string.
- No `hidden`, `etag` or completion date. `lastModified` is assumed to match the REST `updated` (to check with the script).
- Error codes aren't documented.
- It isn't the REST API, so a result here is strong evidence, not proof.

Setup by hand: list `sync-check-A` with 4 parents `P1` to `P4`, 2 subtasks each (`P1a`, `P1b`...), and 3 plain tasks `S1` to `S3`; an empty list `sync-check-B`. Before each check, record every task with `list_tasks` (`state: ALL`, `includeDeleted: true`).

| Check | MCP steps | Script |
|---|---|---|
| G1 | `delete_task` P1, then `get_task` P1a, P1b: `deleted`? | confirm |
| G2 | `complete_task` P2, then `get_task` P2a, P2b: `completed`? | confirm |
| G3 | `uncomplete_task` P2a while P2 is completed; `uncomplete_task` P2, then `get_task` P2a, P2b | confirm |
| G4 | `move_task` P3 to B, then list A and B with deleted tasks: ids, `parentTaskId`, anything left in A? | confirm |
| G5 | not possible | **needed** |
| G6 | not possible | **needed** |
| G7 | `complete_task` then `uncomplete_task` S2, `list_tasks`: new position | **needed** for the raw value and hidden tasks |
| G8 | `move_task` S3 after S1, compare `lastModified` of all siblings | confirm on `updated` |
| G9 | documented: deleting twice has no effect | **needed** for the HTTP status |
| G10 | `list_tasks` with `includeDeleted` after 1 day, 7 days, 30 days | **needed** for `showDeleted` |
| G11 | not possible | **needed** |
| G12 | not possible | **needed** |

P4 is a spare, for repeating a surprising result.

Already stated by the MCP reference, to confirm on REST:

- Moving a task also moves its subtasks and keeps its id (supports G4).
- A subtask moved alone to another list becomes top-level.
- Completed tasks can't be reordered.
- A repeating task can change list, with its whole series. The REST reference says it can't.

### Results on the REST API (2026-12-30)

This is the API Taskfolio uses: where it differs from the MCP results below, it wins.

- **G1, G2, G4, G8, G9:** confirmed. Deleting twice succeeds.
- **G3, G7: different from MCP.** A task completed through REST isn't hidden and **stays in place**, also when reopened. A subtask reopened under a completed parent stays under it. Only **hidden** tasks go to the top when reopened, and become top-level if their parent is completed or is itself a subtask. Google's MCP server hides the tasks it completes, which explains the difference; Google's own apps probably do the same (not checked).
- **G5:** a deleted, hidden or other list's parent or previous task gives **404**. A malformed id gives 400. A previous task with another parent, or a move under itself, gives 400.
- A task inserted or moved under a completed task is accepted, but becomes **completed**.
- **G6:** nesting deeper than one level is **accepted**, by insert and by move.
- **G11: `If-Match` works.** An update with an old ETag is refused with 412, so conflicts can be detected. The ETag also changes with the position, for the moved task and the ones it shifts, although their dates don't: it reveals reorders.
- **G12:** `parent`, `position` and `updated` are ignored. **`hidden` is ignored too**, so the comment in `TaskRepository.asTask` is outdated.
- **An update restores a deleted task**, unless it sends `deleted: true`. The task goes to the top, at top level if its parent is deleted; its subtasks stay deleted. A PATCH without `deleted` doesn't restore it.
- Moving a deleted task gives 404.
- The position of a hidden task keeps the milliseconds of its completion date. `computeCompletedTaskPosition` truncates them.
- An update without any change still modifies the task's date.

Consequences to handle:

- [x] Editing a task that was deleted on another device doesn't bring it back (fixed)
- [~] Subtask created offline under a parent completed elsewhere: becomes completed
- [x] Completed tasks were sorted by position, which is only based on the completion date for hidden ones: last completed are now first, as in Google Tasks app, checked with a hidden and a non hidden task (fixed)

### Results with the MCP server (2026-12-30)

Observed on the test account, in the lists `sync-check-A` and `sync-check-B`, and on the hierarchies of `list1`. Still to confirm on the REST API.

- **G1, confirmed.** Deleting a parent deletes its subtask. Restoring the parent does **not** restore the subtask; restoring the subtask afterwards puts it back under its parent.
- **G2, confirmed.** Completing a parent completes everything under it, on three levels too.
- **G3, partly wrong.** Reopening a parent leaves its subtasks completed, as reported. But a subtask **can** be reopened under a completed parent: it becomes a **top-level** task, and stays there when the parent is reopened. If the parent was reopened first, the subtask goes back under it.
- **G4, confirmed.** Moving a parent to another list carries all its subtasks, on three levels too, and keeps ids and hierarchy. Dates of the parent and subtasks change. The source list keeps no deletion marker.
- **G6, partly.** `list1` already contains `task1` > `sfdsfsd` > `sfsf`: Google stores three levels. How they were created is unknown, so whether REST accepts it is still open. After completing the tree, then reopening it from the top, the third-level task came back as top-level: Google flattens it.
- **G7, partly.** A reopened task goes to the **top** of the list, not to its old place. Tasks after it shift down. Hidden tasks not tested.
- **G8, confirmed.** Reordering changes neither the date of the moved task nor of its siblings, so filtering on `updatedMin` alone misses reorders.
- **G9, partly.** Deleting twice succeeds, and changes the task's date again.
- **Deleted task, new.** It can still be edited and completed, and stays deleted. It can't be moved, nor used as the previous task. The first version of the fake refused edits with a 404: corrected.
- **G10, started.** `S4` was deleted on 2026-12-30 and should be looked up again after 7 and 30 days.
- A restored task also goes to the top of the list.

A list's own date tells which lists need a full listing, but not everything:

| Change | Task date | List date |
|---|---|---|
| Edit title or notes | changes | **doesn't change** |
| Reorder | **doesn't change** | changes |
| Complete, reopen, delete, restore | changes | changes |
| Move to another list | changes | changes on both lists |

So neither date is enough alone. Do a full listing of lists whose date changed, and an `updatedMin` listing of the others to catch edits.

**Same on REST** (2026-12-31, desktop app): after a title edit, neither the date **nor the ETag** of the list changes; after a reorder, both do. The ETag of a list doesn't tell more than its date.

## Test fakes

`InMemoryTasksApi` and `InMemoryTaskListsApi` are replaced by `InMemoryGoogleTasks`, one account shared by several connections (the app, another device). It follows the behaviour above and has its own tests. All the differences found (`k01` to `k06`) are fixed.

It was corrected after two runs of the script. One assumption is left: subtasks of a task moved under a completed task are completed too.

Existing test to fix: `move task to list` in `TaskRepositoryCRUDTest` passes by luck. It misses `v04` because the moved task and the destination list both have id 2.

## What changed from the first draft

- "Update task / subtask from local offline + sync" was checked as OK: it was broken (`f05`).
- "Delete anything remotely" was KO: it now works at the next sync (`r02`, `r03`, `r04`).
- "Move task to top" was KO: it worked online (`o06`), not offline (`f11`).
- "New task then indent" worked when the creation had finished (`o04`), not while it's in flight (`x02`).
- "Move subtask to another list, invalid position" is `v02` and `v04`.
- "New task ordering" is `f02`; "local subtask offline" is `f03`; deletions offline are `f07` and `f08`.
