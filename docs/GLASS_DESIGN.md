# Frogram X glass design code

This is the reference for new and existing floating UI. Shared implementation:
`GlassStyle`, `GlassMenuStyle`, `GlassRippleDrawable`, `GlassPageHeader`, and the
`glass*` theme roles. Colour derivation and contrast are documented in
[GLASS_COLORS.md](GLASS_COLORS.md).

## Shapes and feedback

- Folder selection and folder press feedback have capsule ends. The radius is
  half the current visible height, never a fixed small corner radius. Wide folder tabs remain capsules after the label opens.
- Icon feedback is a centred 44dp circle within the original touch target.
  Keep touch targets at least 48dp. Ripple masks may not spill outside the button.
- A tab can reserve its expanded layout width while showing only an icon/counter.
  The mask follows the **visible** width and RTL edge on every animation frame.
  Cropping an expanded capsule creates a square end and is not acceptable.
- Header, page/profile cards and menus use 26dp corners, capped at half their
  visible height. Multirow/pinned headers retain this card radius as they grow.
  Floating header action rows (`TopBarView`) keep the 36dp height and flat
  translucent appearance of the other top-bar blocks (no top divider or filled
  button boxes), with a 44dp circular dismiss control centered 26dp from the
  glass start edge (collinear with `BackHeaderButton` above it) and equal-weight
  actions starting at 48dp (14dp end margin for multi-action rows, symmetric 48dp
  end margin for centered single-action rows) with rounded capsule press ripples.
  Neutral actions use `glassActive`; destructive actions preserve `textNegative`
  without bleaching to white on bright backdrops.
  These are different from capsule tabs and circles; do not substitute a universal radius for all shapes.
- Menu rows use 16dp corners, 48dp height, 15sp medium labels and 14% accent press
  fill. Selected filter rows have a 12% accent fill. Padding inside the surface is
  6dp; icon/text gap is 16dp; row start/end padding is 16/20dp (mirrored in RTL).

## Spacing and colour

- Floating header cards share one geometry on chat/list/settings/profile pages:
  8dp side margins, top at status inset + 3dp, bottom at the logical header
  bottom + 6dp, and controls shifted down by 4.5dp to centre them in that shell.
  Ordinary settings rows and profile/management cards begin 18dp below the logical header, leaving 12dp below the visible shell.
  Folder settings use a fixed compact header, with a separate Edit name action
  that activates its title field. Keep icon selection and visibility in the body;
  no expanded-avatar spacer, collapsing title or rectangular header backing.
  Folder inclusion/exclusion pages retain a compact title/search action. Selected
  chats/types are removable capsules in a separate rounded body group, followed
  by the type/chat lists. These rows use the shared card insets and colours.
- Menus have an 8dp gap and 8dp screen clearance. Chat menus follow the visible
  header/player; settings/profile overflow menus follow the actual overflow
  button bottom, including when the photograph is expanded. Never anchor those
  menus below the entire expanded photograph.
- Use `glassText`, `glassTextSecondary`, `glassIcon`, `glassActive`,
  `glassPlaceholder`. Do not choose unrelated black/grey/accent values per widget.
- Light themes use the accent-derived contrast-adjusted palette. Night Blue keeps
  its current active/inactive roles. Only neutral black themes reverse those
  folder roles. Badge fill follows its own tab's animated icon/text colour;
  badge digits contrast with the fill and inactive folders retain the filled badge.
- On dark glass, use the existing blurred backdrop to brighten foreground
  content by region. Sample each visible tab's icon/label area and use the same
  animated ink for its badge fill. Apply the same rule to floating menu rows,
  archive headers, composer actions, formatting tools, bot keyboards and
  recording controls, preserving the contrast of solid-colour buttons and avatars.
  Keep light glass on its semantic palette. Reuse the surface's existing capture;
  foreground changes inside a glass panel must not feed back into that capture.
- The status scrim is neutral white/black, never accent-tinted, and ends 12dp below
  the status inset with a smooth fade. Android owns the actual status icon colour.
  On Android 11+, connection-state UI never requests LOW_PROFILE: notification
  and connectivity icons remain visible during reconnects and their exit delay.

## Settings and profiles

- A glass main block precedes the settings rows. Ordinary subpages share the
  same shell; each retains its own actions, scrolling and editable content.
- The expanded profile/settings avatar stays inside the rounded main block.
  Keep the stock continuous avatar-to-compact-header motion, image viewer origin,
  search/media transitions and hit targets. Expanded name/status begin 26dp
  from the start edge, aligned with the back-arrow glyph. Compact avatar/text
  keep their usual layout. The expanded-avatar spacer reserves height only:
  never draw a rectangular filling behind the rounded avatar/header.
  Clip photograph scrims to the avatar's current bounds and radius throughout
  its collapse, so they cannot tint a rectangle outside the shrinking photo.
- Use white text/icons only over the expanded photograph, blending continuously
  from glass roles as the photograph expands. A missing avatar must remain legible.
- Without a photo, keep the round placeholder, name and status in the compact
  header. The list only reserves the standard page clearance. Real photos keep
  the expanded spacer and continuous collapse.
  Bot profile actions occupy adjacent slots. Reserve title space for the chat,
  overflow and available edit actions.
- A player enters below the main card, with its reserved page row offset by
  12dp; translate its input coordinates by the same amount. Clip it below that card during expansion
  so it cannot cut off the avatar or cover the title. Fade its controls in only
  over the final 20% of its reveal, avoiding a thin fragment of a card/controls
  while the photograph still occupies the header. Hidden controls reject touches.
  The floating audio player's close and play/pause controls use the
  header button half-width (28dp) as their inset from the glass edges. Sample the player
  backdrop separately under the title, subtitle and each action. Blend those
  foreground factors between pages during navigation and keep the semantic
  theme colours on light glass.
- Settings and profile rows scroll behind the floating header to the screen edge.
  Extend the page's painting viewport without moving the original rows or
  changing the logical viewport, clearance, scroll origin, avatar-collapse or media coordinates.
  Keep the additional rows above the viewport attached only as far as the header.
  Open clipping along the scrolling-container path, preserving row/icon clipping.
  Every attached row keeps an explicit clip to its own bounds: allowing list
  overflow must not let a row's background erase its neighbours. Restore its
  original clip on detach/recycle.
  The extended page itself remains clipped to its own viewport. Cached horizontal
  media pages must not escape sideways over the chat during back navigation;
  software backdrop sampling respects that same outer boundary.
  Do not use RecordingCanvas viewport rejection to cull overflow rows: its local
  recording bounds end below the header although HWUI can still display those
  child nodes above the list. Retain software capture rejection for performance.
  On Android 12+, settings lists include header overflow in their physical viewport, with
  equal extra top padding. Android's stretch effect must retain the rows behind
  the header during pull, hold and release. Preserve the original logical row
  origin, scroll extent, saved scroll positions and expanded-header factor.
  Establish the viewport before initial layout and preserve attached row anchors
  when insets change; profiles/chat media keep their own viewport geometry.
- Sample only rows intersecting the small glass capture. The page paints the
  neutral background beneath these rows; the header must not paint an opaque
  rectangle over them. Invalidate on descendant/scroll/theme changes (ignoring
  self-invalidations of `CustomRecyclerView` such as scrollbar fades), disable
  sampling for inactive pages and release closed-menu backdrops. During scroll and
  glass-overflow capture, cull off-bounds children before per-row clipping and use
  rectangular row clips when a row has no rounded corners. Light themes draw card
  shadows from a cached hardware 9-patch texture strip rather than per-frame
  `setShadowLayer` blur rasterization.
- Profile and settings information/action rows form rounded groups with 8dp side
  margins and 26dp outer corners. Use a quiet accent-derived filling, 14% accent
  press feedback and inset separators at 10% glass text opacity. Profile values
  retain their original 16sp, descriptions 15sp and captions 13sp; icons use
  28dp. Centre icons beside the first two text lines (value and caption for
  short fields, the first two body lines for a long description), rather than
  aligning them to the first line. Use compact 68dp information rows and
  56dp single-line action rows. Grow multiline rows only as their content needs,
  with approximately 16dp top and bottom clearance, one aligned text column
  64dp from the card start and 20dp end padding. Measure text with those same sizes
  and insets. Apply the same groups to settings subpages, pickers and settings
  editors, keeping the original font sizes, destructive-action colours, input
  behaviour, focus/keyboard handling, and control measurements. Clip group
  corners and press feedback together. Ordinary single-line controls use 56dp;
  two-line controls use 68dp. Sliders, session/device rows and editors retain
  their content-specific heights and must not be forced into a text-row height.
  Section titles and help text stay outside the cards. Replace legacy section
  shadows with the shared card surface, retaining their spacing.
  Light themes use a soft neutral 2dp shadow with a 1dp downward offset and a
  thin contour at 9% glass text opacity. Separate each whole group from its
  background without adding borders or shadow seams between joined rows. Dark
  themes retain the quiet existing filling. This separation also applies to
  profile groups. Chat/message lists keep their layouts.
- Modal bottom option and settings sheets (`OptionsLayout`, `showSettings`,
  `ColumnDataPicker`) float in a shared `SettingsCardSurface` card (`8dp` side
  margins, `10dp - 2px` bottom margin above system navigation insets so menus sit
  at composer height without letting the `24dp` composer block peek underneath,
  `24dp` rounded outer contour and `6dp` internal vertical padding, extending
  reveal/hide slide distance by the card's bottom margin so it clears the
  viewport cleanly). Omit legacy top and separator `ShadowView` bands and footer
  `filling` slabs in favour of `16dp`-inset hairline dividers, `16dp` rounded
  `GlassMenuStyle` row/footer press pills (`50dp` option rows with `6dp`
  horizontal margins, `44dp` footer pills, and `20dp` concentric `48dp` commit
  buttons in `ColumnDataPicker`), and aligned `ProfileCardBackground` list rows
  inside expandable settings sheets.
  Long-press chat previews use a single clipped 26dp card with 8dp side
  clearance. The header and 56dp quick-action bar share the profile card
  surface. Keep circular feedback under the finger and the capsule label
  inside the card. Offer Add to Folder alongside Archive. The single-chat
  folder picker offers an unchecked archive option for eligible chats.
  Archive only after confirming membership in the saved folder.
  Draggable bottom sheets (`BottomSheetViewController` and `StickerSetWrap`)
  round their top edge up to `26dp` when floating below `HeaderView.getTopOffset()`,
  stroke the light-theme `0.75dp` (`9% glassText`) top contour, and transition
  smoothly to `0dp` at the full-height top offset. On the message-options page
  (`MessageOptionsPagerController` with message options shown), the sheet floats in
  that same `SettingsCardSurface` card (`8dp` side margins, `10dp - 2px` bottom
  margin above system navigation insets, `24dp` rounded corners all around,
  `ProfileCardBackground` filling, `16dp`-inset `0.75dp` divider below the
  reactions strip, `12.5dp` reaction row horizontal padding for aligned leftmost
  reactions, `6dp` vertical list padding, `50dp` option rows with `6dp`
  horizontal margins, `12dp` inner padding, and `16dp` `GlassMenuStyle` feedback
  pills), smoothly widening to edge-to-edge when swiping to viewers/reactions
  tabs or expanding the emoji reaction picker (whose window contour stays inside
  `reactionsPickerWrapper` without drawing a mid-screen `headerTranslationY`
  outline); `StickerSetWrap` replaces legacy footer/top shadows with a
  `16dp`-inset separator and a `44dp` `GlassMenuStyle` footer pill. Header-anchored filter/toggle popups on glass screens attach the
  same floating glass surface, dismiss outside touches on `ACTION_UP` past touch
  slop rather than `ACTION_DOWN`, and lock system predictive-back gestures that begin
  while an overlay window is open so one swipe dismisses only the overlay.
  Group management uses those same settings cards, including its editable fields
  and action rows; retain the profile header and its own scroll geometry.
  Both the base list and its participant pages preserve their original padding:
  never add standalone settings-page clearance to these synchronized lists.
  Check repeated drags through the pinning boundary and idle stability after release.
  Management tabs have 6dp clearance above and 4dp below from their initial position
  through pinning. Their compact header needs no separate expansion animator.
  Their tab labels replace the repeated list headings (Admins/Restricted/Blocked).
  Profile attachment content starts 4dp closer to its island; keep date labels visible.
  Base and participant lists use one handoff range; reserve the base scroll tail
  independently of member counts, including when switching to empty or short tabs.
  Member tabs in group/channel information and management use the shared cards
  with 50dp avatars and a 72dp text column. At the end of a short member list,
  keep 4dp between the pinned tab panel and the first visible row or heading.
  Without tabs, use the standard page clearance. Calculate the available scroll
  from the styled row heights and the viewport after its system insets.
  Short attachment lists also stop below the pinned panel. Longer lists can
  use the full scroll range behind the glass.
  Allowed reactions use independent rounded tiles in the four-column grid, with
  equal 8dp horizontal gaps/outer clearance and 8dp row gaps. Full-width controls
  keep their normal groups. Never combine the legacy grid filling/spacing with
  card decorations; mirror tile insets in RTL and use semantic glass captions.
  Editable settings headers use glass text/hint/icon roles too; never carry
  white legacy header text or placeholder glyphs onto light glass. Tabbed settings
  pages share the floating shell and capsule feedback. Invalidate the list itself
  on theme changes so its contour/shadow display list updates without a scroll.
  A second header row of tabs has the same 12dp side inset as profile media tabs,
  keeping its selection/press capsules inside the rounded glass shell.
  Settings and chat separators keep their original line length, centred
  horizontally within the group or chat row, and resolve their fill/stroke from
  the current theme when drawing. Fill only their own bounds; never cache a
  previous theme filling.
  Settings cards and editor pages use compact floating hints with 12dp
  internal hint travel and unified 18dp list clearance from the logical header
  (12dp visible gap), collapsing any redundant leading top spacer rows.
  Account avatars and session glyphs share the 28dp/64dp icon/text columns;
  light-theme device glyphs use quiet grey with a small accent tint.
  Profile headers pull trailing `More` (`-8dp` start margin with midpoint seam
  dispatch) into matching ~29.5dp visual glyph spacing with `Call` and `Open Chat`.
  Popular sticker/emoji packs use separate 26dp cards, 8dp side margins and
  12dp gaps; pack preview grid cells and install buttons keep their hit targets.
  Floating confirmation buttons use the header glass and semantic icon colour,
  retaining their original 56dp circle, 4dp outer padding and progress states.
  Software backdrop capture draws the row's stable filling without executing its
  live RippleDrawable, preserving the RenderThread press animation.
- Expand the message reaction grid at a stable column count. Keep the
  rounded reveal aligned with the compact strip and its action buttons.
  Clip the grid at the expand control and reveal it with the opening factor.
  The arrow has circular press feedback and no separately painted colour block.
  Opening the Premium picker must not rebind all installed emoji packs.
  Use one continuous sheet fill through expansion, ending at the same
  `filling` colour as the emoji section bar. Swiping the reaction grid to
  full height reveals the gallery-style glass header with a 26dp radius,
  8dp side insets, adaptive glass title and close button, and a neutral
  status fade. The sheet extends behind the header. Reverse the reveal
  with the scroll position, including partial drags.
- Profile media tabs use a separate glass island, semantic glass colours and
  capsule selection/press feedback. Dates such as Today/Yesterday/month/year
  remain visible below the tabs from the initial view. Reserve space for the
  full tab panel before the first media header, and synchronize nested scrolling
  through the full profile range. Do not mask the date headers or add opaque
  backing. Pin the panel 6dp below the main header; media rows
  continue behind both islands to the top edge. Preserve the existing media
  search/selection actions, avatar collapse and nested-scroll coordinates.
  Hide the old opaque merging bridge and shadow. Exclude glass panels from
  backdrop sampling and ignore their own invalidations to avoid feedback loops.
- Horizontal page navigation uses the same stationary glass-shell morph as
  main-to-chat. Cross-fade the header contents inside the changing rounded shell.
  Expanded avatar headers keep their live hardware foreground during navigation.
  A compact chat and its own photo-free profile keep the outgoing avatar,
  title and status fully visible through the slide and through gesture reversal.
  The profile and chat actions can still dissolve independently.
  Reversing an Android back gesture must reveal the avatar, name and status while
  the finger is still down, including at zero progress; never wait for cancellation
  to finish or reuse an empty foreground snapshot, and re-record evicted hardware
  `RenderNode` display lists from their retained `Picture` before drawing.
  The page content keeps its normal slide. Each foreground keeps its own
  endpoint expansion during the dissolve; applying the interpolated shell
  height to both foregrounds displaces folder tabs and avatar text. Expanded
  photos must be clipped to the shell on intermediate frames and endpoints.
  Reserved pages also paint their status-area background while sliding, so
  the outgoing page cannot expose black window strips beneath the status fade.

- During chat navigation, move the blurred image with the message list inside
  the stationary header and composer. Refresh changed rows on the next frame,
  including photos decoded mid-slide. Keep the idle capture budget after settling.
- Video-note recording places a circular flash toggle next to camera switching
  and view-once controls. Spread white radially from the live front-camera
  circle to the farthest corner with a soft outer edge over 280ms, keeping a
  44dp feathered radial halo around the preview circle and smoothly ramping the
  window's `screenBrightness` up to `1.0f` and back to its previous value on
  toggle-off, reset or detach. Reverse the same motion on toggle-off, including
  mid-animation taps. Keep the circle and recording controls above the light.
  Use the torch on a supported rear camera. Clear the light when switching
  lenses or leaving recording.
- Use the compact glass message dialog for discarding voice and video drafts.
  Keep cancellation and destructive actions distinct. Discard closes the
  preview even while encoding or merging is pending.
- Resolve header text, typing and mute colours against the current theme.
  Reset adaptive overrides on a zero sample after a theme or surface change,
  including pinned messages, reply previews and composer buttons.
- The composer glass follows the laid-out input in the same frame. On line
  wrap and deletion, the surface grows or shrinks from the top and its bottom
  stays aligned with the input. Reply and keyboard offsets share that geometry.
  Empty and single-line composer text retain the original 12dp vertical padding,
  top gravity and baseline inside the existing 49dp minimum input height. Wrapped
  drafts use compact 3dp top/bottom padding, measured before laying out the glass.
  The composer glass pins its corner radius to its single-line `49dp` capsule radius
  so expanding onto multiple lines or revealing a reply header keeps identical corner
  curvature with no radius jump.
  Preserve horizontal button gutters. Scrollable composer text has a short
  10dp alpha fade at the top and bottom
  where text continues outside the viewport. Anchor masks at the exact visible
  text bounds after compound padding, and clip beyond them so glyphs cannot
  reappear outside the fade. Do not use native padding-inset fading edges with
  `NoClipEditText`. Fade only the input content; keep
  the glass surface and adjacent buttons intact, with no theme-colour overlay.
  When the draft exceeds 10 lines in normal compose mode, `SendAsFileButton`
  (`55dp x 49dp`, aligned with `emojiButton` margins and floating directly
  above `emojiButton` inside the `60dp` start gutter) animates in using the
  standard `44dp` centered circular `GlassRippleDrawable` feedback, `glassIcon`
  inactive tint, and `glassActive` tinted halo/ring when toggled on to send the
  untruncated draft as `message.txt`.

- Use the circular content mask for video notes in both the chat and its
  backdrop. Reuse a completed small video sample while the next GPU readback
  runs off the UI thread. On window return, renew the sample and blur history.
  A delayed row refresh must still reach a stationary surface after an image
  finishes loading. The recording mask belongs to the output circle and keeps
  the same shape when the camera texture or orientation changes. Compute the
  square crop in display coordinates and use the camera's SurfaceTexture
  transform once for both the live preview and the encoder. Keep the outgoing
  camera's crop during a switch.
- The emoji/sticker/GIF keyboard keeps full-width media content inside a
  top-rounded panel (`28dp` corners concentric with the `44dp` capsule header at
  `6dp` top inset, `0.75dp` contour stroke) beneath a **pinned** floating 44dp
  capsule header (`8dp` side margins, `6dp` top margin, `ChatGlassDrawable` live
  blur of the scrolling pager or dark glass in the media editor) over a soft top
  fade scrim so emojis, stickers and GIFs scroll continuously and blur beneath
  the capsule without hiding it. Active emoji/sticker/GIF sections use the
  shared glass pill selection halo and semantic `glassIcon`/`glassActive` roles
  (white/dimmed-white on neutral black themes), cross-fading smoothly with a
  subtle shift and scale between emoji and stickers/GIFs. Keep the Premium
  emoji pack list bounded before the trailing stickers/GIF toggle (`48dp` end
  clearance) and mask overflowing horizontal strip edges with a `DST_OUT`
  alpha fade on both emoji and media headers so icons never overlap or clip
  hard against the capsule arcs. Defer showing the panel until IME dismissal
  completes and size it using `extraBottomInsetWithoutIme` so it never stacks
  above the soft keyboard. Follow both top
  arcs with the fade on all three pages. Saved GIFs share the attachment
  gallery geometry with 6dp side insets, 2dp gaps, square internal seams
  and a single 20dp outer clip that follows the visible grid.
- The chat attach menu (`MediaLayout` + `MediaBottomBar`) morphs directly out
  of the floating chat composer capsule (`8dp` side margins, pinned `24.5dp`
  corner curvature, live `createGlassSurface` backdrop sampling messages,
  videos and wallpaper), fading out draft contents and reply chrome while
  smoothly resizing from multiline/single-line composer height to the `52dp`
  floating tab capsule. Tabs share the `Roboto Medium 11.5sp` typography and a
  single continuous sliding capsule (`height/2` radius, sheen, `0.75dp` rim and
  gentle liquid swell) with crisp dark-theme contrast on both Night Blue and
  neutral Night Black. Upper attach panels (`MediaContentView`) float `8dp`
  above the capsule in `26dp` rounded cards with symmetric padding (no grab
  handle bar), full floating bottom reserve so bottom rows are never clipped,
  `8dp` inner horizontal list padding aligned with the expanded header controls,
  subtle contour, cross-fade tab switching, and smooth expansion behind the
  status bar into a floating glass `HeaderView` (with adaptive dark-glass
  text/icons and dedicated white/black `StatusBarScrim`, shared across Gallery,
  Files, Contacts, Location and Inline Bots) transforming in place from the
  chat's dimmed floating header while content scrolls behind it. Dynamic top
  header clearance applies only once the card top meets the floating header pill
  so mid-expand frames never show a blank top band. Contacts and Location keep
  floating glass search headers (no legacy grey search slab). Location hides its
  legacy `ShadowView` and bottom shadow touch overhang, adds a subtle hairline
  divider beneath the send bar, keeps symmetric map insets for the attribution
  and GPS button, and aligns its map cleanly with the rounded card top during
  expansion.
  Floating Gallery keeps an `HD` default toggle left of `⋮` (omitting the Bing
  search action), uses symmetric `6dp` outer edge insets inside the `26dp`
  floating card with a concentric `20dp` outer viewport clip (so only outer
  corner media are rounded), thin `2dp` inter-tile gaps and straight `0dp` inner
  corners, capsule video duration pills clear of the outer corner curve, and
  smoothly scales to `8dp` full-screen edge margins on expand,
  and uses a viewport-capped floating `GlassMenuStyle` bucket picker (`26dp`
  rounded glass card, `16dp` row pills, `36dp` rounded album thumbnails, count
  subtitles and active checkmark, clearing the system navigation bar). Fullscreen
  media preview rounds only the top corners of the bottom editing block (no
  contour or border) and places a round `HD` toggle (`2560px`) directly beneath
  the selection circle for photos (or directly in the selection circle's top-right
  slot in camera/single-media editing where the selection circle is hidden), and
  fullscreen message photo viewing shows a
  compact rounded `HD` badge right of the header counter for high-resolution photos.
  Inline bots resize smoothly to fit small bot counts. Attach panels drag freely up
  until roughly one-third of the screen remains above the card before magnetically
  snapping to fullscreen, and releasing after any upward drag expands smoothly to
  fullscreen. Row zero starts at the recycler padding with no extra grid gap.
  A downward drag from the top of fullscreen returns to the floating card in
  one gesture. Pulling that card down keeps the categories anchored until
  dismissal. Dismissing from either collapsed or expanded states re-syncs the
  composer capsule geometry, morphs the bottom bar back into the composer with
  exact reverse timing and single-layer glass handoff (overlapping tab/composer
  cross-fade), and slides the upper card completely down past the bottom edge of
  the screen behind the bar. Attach panels keep row 0
  anchored below the floating header bar so a single downward swipe collapses,
  and use theme-accented `fileAttach` circles on light themes. Empty, error and
  permission states size the floating card compactly to their centered message
  and optional `36dp` capsule action button (disabling upward expansion) rather
  than leaving tall blank slabs. Pressing Back on any
  expanded attach panel collapses back to the floating card before dismissing.
- Overflow header menus (`MenuMoreWrap`) use `ColorId.glassText` labels,
  `ColorId.glassIcon` icons without blocking drawable `ColorFilter` overrides,
  and live `setAdaptiveForegroundListener` updates so both text and icons adapt
  continuously to dark glass backdrops matching the floating header bar.
- The bot keyboard sits at the composer's bottom clearance. Keep the system
  inset in the outer margin, away from the scrollable viewport, and measure
  every button against the same content height. Hand over to and from the
  system keyboard without cancelling pre-draw frames. Keep the bot keyboard
  toggle available when the user taps the message field. The slash button is
  available when the reply keyboard is absent and the bot provides commands.
- Update notices (`SnackBar`) float above the system navigation inset in the
  same live `ChatGlassDrawable` shell (`createMenuGlassSurface`, `26dp` corners,
  `8dp` side margins, adaptive dark-glass text/version/action tints) as the top
  and bottom bars, with a `36dp` capsule glass action pill. The update dialog, `MessageDialogStyle`
  popups and framework `AlertDialog` windows share `GlassDialogStyle`: a 26dp
  clipped frosted window-glass card (`ChatGlassDrawable` with `PixelCopy`
  backdrop, adaptive dark-glass labels and an opaque fallback fill before the
  first sample arrives), 14dp rounded pill buttons with press feedback and
  dimmed disabled states, and WCAG-checked action colour contrast. The update
  dialog keeps its scrollable changelog, separate progress and actions, accent
  icon in a softly tinted circle and a single 10%-glass-text hairline rule.
- Chat search reuses the composer glass, 8dp side gutters and bottom clearance.
  Collapse multiline drafts to the 49dp capsule while exchanging controls in
  both directions. Use separate round glass arrows for result navigation and
  an anchored sender menu above the bar. Short lists wrap their rows and long
  lists scroll within the available space above the keyboard.
- The chat-search calendar (`GlassCalendarDialog`) uses a single headerless
  `26dp` frosted glass card (`ChatGlassDrawable`, no opaque Material header
  slab) with a tappable month/year selector pill (`LLLL yyyy` + rotating
  chevron) and two `40dp` circular prev/next arrows, localized two-letter
  weekday headers, a dynamic month grid sized to the exact week count (4–6 rows,
  no empty trailing row), swipe/animated month changes, an in-card 3-column
  year grid, a hairline `10% glassText` divider, and compact single-row `38dp`
  `14dp`-radius pill actions (`Beginning` on start, `Cancel` and solid `OK` on
  end, keeping `primaryFill` white on neutral dark themes with WCAG-contrasting
  ink and dimming only out-of-range days and disabled arrows). Short landscape
  windows use compact row heights and cap the scrollable body so the header and
  actions stay visible.
- Confirmation sheets keep the title and options on one continuous card fill
  with a thin separator. Light-theme floating group calls use the header
  accent over a 12% tint of the same colour.
- Poll options with photos reserve 44dp at the right edge for a 36dp square
  preview with 6dp corners. The preview opens the photo stack in display
  order. Tapping the rest of the option keeps the normal voting behaviour.
- User profiles and own settings show the pinned personal channel (`personalChatId`)
  in a standalone 26dp rounded card (`62dp` compact height) between the avatar
  hero card and the username/phone/bio block, with a `38dp` circular avatar,
  title, subscriber count and right-aligned last post date sharing the `64dp`
  text column and `20dp` end inset. In own profile and settings, tapping opens
  the channel picker (`GetSuitablePersonalChats` / `SetPersonalChat`).
- The built-in photo camera defaults to CameraX with a shared `UseCaseGroup` and
  `ViewPort` so viewfinder framing and captured photos match, and keeps
  `CAPTURE_MODE_MINIMIZE_LATENCY` on the preview's sensor/colour pipeline.
  A compact lens strip above the shutter shows only real detected cameras;
  tapping snaps to optical stops and holding expands a logarithmic tick ruler
  for continuous multi-lens zoom. Tapping the viewfinder shows an AE/AF corner
  reticle with a side vertical exposure slider.

- Floating chat date labels gain a soft shade on light wallpaper or chat
  backgrounds. Introduce it as the label detaches from its row and fade it
  out with the label. Use the existing wallpaper fill or photo palette.

- The navigation drawer (`DrawerController`) is a full-screen start-edge
  navigation destination rather than a separate fixed-width sheet over the
  window. It shares the floating `HeaderView` (`ComplexHeaderView` with
  collapsed `26dp` liquid-glass pill and expanded avatar/photo hero card),
  top `Settings` action (Night Mode lives in the drawer body card rather than
  the top header bar), `FloatingPlayerGeometry` top offset, and `SettingsCards`
  `26dp` rounded card groups (`8dp` side margins, hairline card dividers).
  `Accounts` uses a clean `56dp` single-line row (`TYPE_SETTING`, no subtitle
  account-names summary) and expands smoothly as one unified `ProfileCardBackground`
  card block from `Accounts` through `56dp` / `16sp` `TYPE_DRAWER_ITEM_WITH_AVATAR`
  account rows (`36dp` aligned avatars, `64dp` text column and aligned `64dp`
  hairline separators) to `Add Account`, with rotating disclosure chevron and
  `GlassCounterColorSet` semantic badges. Collapsing expanded accounts from a
  scrolled position locks and interpolates the collapsing hero header synchronously
  with the accordion rather than snapping on layout clamp.
  Opening from `MainController` (swipe-open or menu tap) uses start-edge
  horizontal parallax (`usesStartEdgeNavigation()`) while `BackHeaderButton`
  morphs between menu and back without `DrawerController` overwriting the button
  tint while unfocused/animating; swiping back toward the start edge, tapping
  back, or predictive back dismisses it back to `MainController`. Switching accounts
  keeps the outgoing drawer hero frozen and immediately dismisses `DrawerController`
  via a horizontal start-edge rebase directly onto the new `MainController`.
  Forward navigation between `DrawerController` and `SettingsController` (same
  account/photo state) keeps the shared hero photo, gradients, title and
  emoji status steady inside the glass header while cross-fading only the
  subtitle and right header menu actions (`SettingsController` opens immediately
  without waiting on session-list RPCs), clips transition foregrounds at the
  outer card bounds (`0.5dp` outside `ChatGlassDrawable.panel`, matching
  `floatingCardClip` without shaving a `1px` perimeter), slides the old and
  new menu/settings card stacks `1:1` horizontally over a seamless neutral
  page background with no inter-screen dimming (`fadeView`) or drop shadow,
  holds translucent glass chrome visible until an incoming occluded cover reveals
  during non-occluded transitions (such as `MainController -> DrawerController`),
  suppresses solid status-area backing over `GlassPageContent`, suppresses
  glass border/status-bar scrim chrome when both endpoints carry occluded
  covers, applies preview state before finishing transition flags, and silently
  removes the reusable drawer from the stack (`removeFromStackAfterForwardTransition()`,
  `preventDestroyOnPop()`) without resetting account switches. Canceling a
  partial open swipe restores the stack before clearing header preview state
  so the menu button returns cleanly to its menu state.
- Telegram Mini Apps (`MiniAppOverlayController` + `MiniAppHeaderView`) render
  in an activity-scoped overlay so minimized sessions retain live WebView state.
  Their floating liquid-glass header shares `GlassStyle` (`8dp` side margins,
  `statusInset + 3dp` top, `26dp` capsule radius, `GlassPageHeader`, semantic
  `glassText`/`glassTextSecondary`/`glassIcon`/`glassActive`, and `44dp`
  centered circular `GlassRippleDrawable` feedback) with `Close ×` and `Back ←`
  before the title/subtitle on the start side and a chevron-down `Minimize`
  action (`baseline_keyboard_arrow_down_24`) on the end side (mirrored in RTL),
  plus a `2dp` rounded loading pill inset `20dp` along the bottom edge. At rest
  (`scrollY == 0`), the WebView starts below the floating pill so top and bottom
  fixed controls remain fully reachable, while `MiniAppHeaderBackdropView`
  samples a thin strip of the live WebView top edge asynchronously via GPU
  `PixelCopy` (Android 8+, never calling software `WebView.draw()` on the UI
  thread so WebGL/game mini-apps stay smooth and artifact-free). It builds a
  `192×24` field matching the page's top edge 1:1 at the seam, progressively
  blurring horizontally (`soft -> wide`) and melting smoothly into a calm
  dominant tone behind the translucent floating glass pill (`0.30` dark veil,
  luminance-adaptive `0.38..0.62` light veil) and status bar (no opaque
  status-bar scrim). The WebView stays strictly pinned below the header so
  inner-scrolling games/SPAs never slide behind the status bar or trigger
  Chromium relayout churn. In bot chats that expose a `BotMenuButton` URL or
  `hasMainWebApp`, a standalone `44dp` circular translucent blue glass button
  (`BotMiniAppButton`, `baseline_apps_24`, clean rim with no hard offset
  shadow) floats `8dp` above the composer's GIF/emoji button on the start edge
  (mirrored in RTL). The bottom `MainButton` uses `16dp` rounded corners. Open and close animate the rounded card and scale/reveal the
  header pill via `MiniAppBubbleMath`; minimize and restore continuously morph
  the clipped card and header shell between full screen and a `52dp` circular
  bot-avatar bubble (with `AvatarPlaceholder` monogram fallback) docked on
  the end edge by default (`10dp` clearance, `8dp` vertical stack gap, up to 4
  live bubbles), preserving stable stack order when restoring and re-minimizing
  any bubble, with `lastUsedAt` LRU eviction, `PipSpringMath` + `DampedSpring`
  edge docking, and a `56dp` bottom-center dismiss target during drag.

## Required visual checks

Check light, neutral black and Night Blue themes, short and long/RTL labels, icons
with counters, missing and real avatars, long titles, portrait and landscape.
For tabs, inspect down/early expansion/mid expansion/release, including cancellation
and rapid switches. For settings/profile, inspect expanded, intermediate and
collapsed avatar/header states and back navigation; static endpoint screenshots
alone are insufficient. Check keyboard/search/media controls and status icons.
Preserve authenticated sessions and existing folders. Remove only owned QA data.
