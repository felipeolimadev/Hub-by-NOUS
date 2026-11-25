import { useEffect, useRef, useState } from "react";
import type { CSSProperties, ReactNode } from "react";

type IconName =
  | "hub"
  | "services"
  | "search"
  | "settings"
  | "arrow"
  | "chevron"
  | "bell"
  | "sun"
  | "refresh"
  | "plus"
  | "tune"
  | "calendar"
  | "video"
  | "headphones"
  | "play"
  | "pause"
  | "next"
  | "previous"
  | "heart"
  | "message"
  | "mail"
  | "check"
  | "close"
  | "external"
  | "moon"
  | "volume"
  | "shuffle"
  | "repeat"
  | "location"
  | "spark"
  | "logout";
function Icon({
  name,
  size = 20,
  ...props
}: {
  name: IconName;
  size?: number;
  className?: string;
}) {
  const paths: Record<IconName, ReactNode> = {
    hub: (
      <>
        <rect x="3" y="3" width="7" height="7" rx="2" />
        <rect x="14" y="3" width="7" height="7" rx="2" />
        <rect x="3" y="14" width="7" height="7" rx="2" />
        <rect x="14" y="14" width="7" height="7" rx="2" />
      </>
    ),
    services: (
      <>
        <rect x="4" y="4" width="6" height="6" rx="1.5" />
        <rect x="14" y="14" width="6" height="6" rx="1.5" />
        <path d="M14 7h6m-3-3v6M4 17h6m-3-3v6" />
      </>
    ),
    search: (
      <>
        <circle cx="10.5" cy="10.5" r="6.5" />
        <path d="m16 16 5 5" />
      </>
    ),
    settings: (
      <>
        <path d="m9 3-1 3-3 1-2 4 2 2v4l4 3 3-1 3 1 4-3v-4l2-2-2-4-3-1-1-3Z" />
        <circle cx="12" cy="12" r="3" />
      </>
    ),
    arrow: <path d="M4 12h15m-5-5 5 5-5 5" />,
    chevron: <path d="m9 5 7 7-7 7" />,
    bell: (
      <>
        <path d="M5 16h14l-2-3V9a5 5 0 0 0-10 0v4Zm5 4h4" />
      </>
    ),
    sun: (
      <>
        <circle cx="12" cy="12" r="4" />
        <path d="M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.5 1.5m11 11L19 19M5 19l1.5-1.5m11-11L19 5" />
      </>
    ),
    refresh: (
      <>
        <path d="M20 10a8 8 0 1 0-1 7M20 4v6h-6" />
      </>
    ),
    plus: <path d="M12 5v14M5 12h14" />,
    tune: (
      <>
        <path d="M4 7h9m4 0h3M4 17h3m4 0h9" />
        <circle cx="15" cy="7" r="2" />
        <circle cx="9" cy="17" r="2" />
      </>
    ),
    calendar: (
      <>
        <rect x="3" y="5" width="18" height="16" rx="3" />
        <path d="M7 3v4m10-4v4M3 11h18m-13 4h3" />
      </>
    ),
    video: (
      <>
        <rect x="3" y="6" width="12" height="12" rx="3" />
        <path d="m15 10 6-3v10l-6-3" />
      </>
    ),
    headphones: (
      <>
        <path d="M4 13v-1a8 8 0 0 1 16 0v1" />
        <rect x="3" y="12" width="4" height="8" rx="2" />
        <rect x="17" y="12" width="4" height="8" rx="2" />
      </>
    ),
    play: <path d="m9 5 11 7-11 7Z" />,
    pause: (
      <>
        <path d="M9 5v14M15 5v14" />
      </>
    ),
    next: (
      <>
        <path d="m5 5 11 7-11 7Z" />
        <path d="M19 5v14" />
      </>
    ),
    previous: (
      <>
        <path d="m19 5-11 7 11 7Z" />
        <path d="M5 5v14" />
      </>
    ),
    heart: (
      <path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0l-1 1-1-1a5.5 5.5 0 0 0-7.8 7.8L12 21l8.8-8.6a5.5 5.5 0 0 0 0-7.8Z" />
    ),
    message: <path d="M21 11.5a9 9 0 0 1-9 9 10 10 0 0 1-4-.8L3 21l1.3-5A9 9 0 1 1 21 11.5Z" />,
    mail: (
      <>
        <rect x="3" y="5" width="18" height="14" rx="3" />
        <path d="m3 7 9 7 9-7" />
      </>
    ),
    check: <path d="m5 12 4 4L19 6" />,
    close: <path d="m6 6 12 12M6 18 18 6" />,
    external: (
      <>
        <path d="M14 3h7v7m0-7L10 14M10 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-5" />
      </>
    ),
    moon: <path d="M20 15.4A9 9 0 0 1 8.6 4 9 9 0 1 0 20 15.4Z" />,
    volume: (
      <>
        <path d="m11 4-6 5H2v6h3l6 5Zm4 4a6 6 0 0 1 0 8m3-11a10 10 0 0 1 0 14" />
      </>
    ),
    shuffle: (
      <>
        <path d="M3 5h3c5 0 7 14 12 14h3m-4-4 4 4-4 4M3 19h3c2 0 3-2 4-4m4-6c1-2 2-4 4-4h3m-4-4 4 4-4 4" />
      </>
    ),
    repeat: (
      <>
        <path d="M4 10V8a3 3 0 0 1 3-3h13m-4-4 4 4-4 4M20 14v2a3 3 0 0 1-3 3H4m4-4-4 4 4 4" />
      </>
    ),
    location: (
      <>
        <path d="M19 10c0 5-7 11-7 11S5 15 5 10a7 7 0 0 1 14 0Z" />
        <circle cx="12" cy="10" r="2" />
      </>
    ),
    spark: <path d="m12 3 2.5 6.5L21 12l-6.5 2.5L12 21l-2.5-6.5L3 12l6.5-2.5Z" />,
    logout: (
      <>
        <path d="M9 4H4v16h5m5-12 4 4-4 4m-5-4h12" />
      </>
    ),
  };
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.65"
      strokeLinecap="round"
      strokeLinejoin="round"
      {...props}
    >
      {paths[name]}
    </svg>
  );
}

function Brand({ name, size = 22 }: { name: string; size?: number }) {
  if (name === "Google")
    return (
      <span className="google-g" style={{ fontSize: size }}>
        G
      </span>
    );
  if (name === "Spotify")
    return (
      <svg width={size} height={size} viewBox="0 0 24 24" fill="#57d990">
        <circle cx="12" cy="12" r="11" />
        <g fill="none" stroke="#10251a" strokeWidth="1.6" strokeLinecap="round">
          <path d="M6 9c4-1.5 8-1 12 1M7 12c3-1 6-1 10 1M8 15c3-.8 5-.4 8 1" />
        </g>
      </svg>
    );
  if (name === "Microsoft")
    return (
      <span className="microsoft-mark">
        {["#f35325", "#81bc06", "#05a6f0", "#ffba08"].map((c) => (
          <i key={c} style={{ background: c }} />
        ))}
      </span>
    );
  if (name === "Instagram")
    return (
      <svg
        width={size}
        height={size}
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.8"
      >
        <rect x="3" y="3" width="18" height="18" rx="5" />
        <circle cx="12" cy="12" r="4" />
        <circle cx="17.5" cy="6.5" r="1" fill="currentColor" stroke="none" />
      </svg>
    );
  if (name === "X")
    return (
      <svg width={size} height={size} viewBox="0 0 24 24" fill="currentColor">
        <path d="M18.9 2H22l-6.8 7.8L23 22h-6.3l-4.9-7.4L5.3 22H2.1l8.3-9.5L2 2h6.5l4.4 6.7L18.9 2ZM17.8 20h1.8L7.5 4h-2l12.3 16Z" />
      </svg>
    );
  return <Icon name="mail" size={size} />;
}

const photo = "/images/lago-di-braies.jpg";
const initialCards = ["calendar", "spotify", "weather", "social", "instagram", "mail", "tasks"];
const services = ["Google", "Microsoft", "Spotify", "X", "Instagram"];
const cardServices: Record<string, string> = {
  calendar: "Google",
  spotify: "Spotify",
  weather: "Google",
  social: "X",
  instagram: "Instagram",
  mail: "Microsoft",
  tasks: "Microsoft",
};
const tracks = [
  {
    title: "Weightless",
    artist: "Marconi Union",
    album: "Ambient Transmissions Vol. 2",
    duration: 489,
  },
  { title: "A Walk", artist: "Tycho", album: "Dive", duration: 316 },
  {
    title: "First Breath After Coma",
    artist: "Explosions in the Sky",
    album: "The Earth Is Not a Cold Dead Place",
    duration: 573,
  },
];
const searchItems = [
  { id: "calendar", title: "Design, meet possibility.", sub: "Google Calendar · Today, 10:00 AM" },
  { id: "spotify", title: "Weightless — Marconi Union", sub: "Spotify · Your current soundtrack" },
  { id: "social", title: "Less, but better. #DesignThinking", sub: "X · Trending in design" },
  { id: "instagram", title: "Somewhere between the noise.", sub: "Instagram · alex.wanders" },
  { id: "mail", title: "Your weekly workspace digest", sub: "Microsoft · Sarah from Linear" },
];
const time = (seconds: number) =>
  `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, "0")}`;

export default function App() {
  const [page, setPage] = useState("Hub");
  const [filter, setFilter] = useState("For you");
  const [cards, setCards] = useState(initialCards);
  const [reordered, setReordered] = useState(false);
  const [connected, setConnected] = useState(services);
  const [playing, setPlaying] = useState(true);
  const [trackIndex, setTrackIndex] = useState(0);
  const [progress, setProgress] = useState(154);
  const [liked, setLiked] = useState(false);
  const [saved, setSaved] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [customizing, setCustomizing] = useState(false);
  const [modal, setModal] = useState<string | null>(null);
  const [toast, setToast] = useState("");
  const [query, setQuery] = useState("");
  const [accent, setAccent] = useState("#c3f0d4");
  const [haptics, setHaptics] = useState(true);
  const [tasks, setTasks] = useState([false, false, true]);
  const [joined, setJoined] = useState(false);
  const [repeat, setRepeat] = useState(false);
  const [shuffle, setShuffle] = useState(false);
  const [lastSync, setLastSync] = useState("Just now");
  const holdTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const touchStart = useRef({ x: 0, y: 0 });
  const pullStart = useRef<number | null>(null);
  const dialog = useRef<HTMLDialogElement>(null);
  const track = tracks[trackIndex];

  useEffect(() => {
    if (toast) {
      const t = setTimeout(() => setToast(""), 3600);
      return () => clearTimeout(t);
    }
  }, [toast]);
  useEffect(() => {
    if (!playing) return;
    const timer = setInterval(() => setProgress((p) => Math.min(p + 1, track.duration)), 1000);
    return () => clearInterval(timer);
  }, [playing, track.duration]);
  useEffect(() => {
    if (playing && progress >= track.duration) {
      if (!repeat) setTrackIndex((i) => (i + 1) % tracks.length);
      setProgress(0);
    }
  }, [playing, progress, track.duration, repeat]);
  useEffect(() => {
    if (modal) dialog.current?.showModal();
    else dialog.current?.close();
  }, [modal]);
  const tick = () => {
    if (haptics && navigator.vibrate) navigator.vibrate(12);
  };
  const notify = (message: string) => {
    setToast(message);
    tick();
  };
  const refresh = () => {
    if (refreshing) return;
    setRefreshing(true);
    setTimeout(() => {
      setRefreshing(false);
      setLastSync("Just now");
      notify("Your demo hub is up to date");
    }, 1100);
  };
  const nextTrack = (direction: number) => {
    setTrackIndex((i) => (i + direction + tracks.length) % tracks.length);
    setProgress(0);
    tick();
  };
  const toggleService = (name: string) => {
    setConnected((c) => (c.includes(name) ? c.filter((s) => s !== name) : [...c, name]));
    tick();
  };
  const move = (id: string, direction: number) => {
    setReordered(true);
    setCards((current) => {
      const next = [...current],
        index = next.indexOf(id),
        target = index + direction;
      if (target >= 0 && target < next.length)
        [next[index], next[target]] = [next[target], next[index]];
      tick();
      return next;
    });
  };
  const dismiss = (id: string) => {
    setCards((c) => c.filter((x) => x !== id));
    notify("Card hidden. Restore it in Customize.");
  };
  const navigate = (name: string) => {
    setPage(name);
    setCustomizing(false);
    window.scrollTo({ top: 0, behavior: "smooth" });
  };
  const filtered = cards
    .filter((id) => connected.includes(cardServices[id]))
    .filter(
      (id) =>
        filter === "For you" ||
        (filter === "Work"
          ? ["calendar", "mail", "tasks"].includes(id)
          : filter === "Music"
            ? id === "spotify"
            : ["social", "instagram"].includes(id)),
    );
  const searchResults = searchItems.filter(
    (item) =>
      connected.includes(cardServices[item.id]) &&
      `${item.title} ${item.sub}`.toLowerCase().includes(query.toLowerCase()),
  );
  const cardHeader = (label: string, brand: string, extra?: ReactNode) => (
    <div className="card-heading">
      <span className="eyebrow">
        {extra}
        {label}
      </span>
      <span className={`brand-anchor brand-${brand.toLowerCase()}`}>
        <Brand name={brand} />
      </span>
    </div>
  );

  function renderCard(id: string) {
    switch (id) {
      case "calendar":
        return (
          <div className="calendar-content">
            {cardHeader("UP NEXT", "Google", <span className="live-dot" />)}
            <div className="event-time">
              <span>10:00</span>
              <span className="time-period">
                AM <span>— 11:00 AM</span>
              </span>
            </div>
            <span className="soon-pill">In 12 minutes</span>
            <button className="card-title-button" onClick={() => setModal("calendar")}>
              <h2>
                Design, meet
                <br />
                possibility.
              </h2>
            </button>
            <p className="muted event-subtitle">Weekly product design sync</p>
            <div className="attendee-row">
              <div className="avatar-stack">
                <span className="avatar peach">JL</span>
                <span className="avatar lavender">MK</span>
                <span className="avatar sage">AS</span>
                <span className="avatar extra">+3</span>
              </div>
              <span className="muted">You and 6 others</span>
            </div>
            <div className="event-location">
              <Icon name="video" size={17} />
              <span>Google Meet</span>
              <span className="tiny-dot" />
              <span>30 min</span>
            </div>
            <button
              className="primary-button join-button"
              onClick={() => {
                setModal("calendar");
                tick();
              }}
            >
              <Icon name="video" size={18} />
              Join meeting
              <Icon name="arrow" size={18} />
            </button>
            <div className="next-event">
              <div className="next-event-line" />
              <div>
                <span className="muted">LATER TODAY</span>
                <p>
                  1:1 with Alex <span>2:30 PM</span>
                </p>
              </div>
              <Icon name="chevron" size={16} />
            </div>
          </div>
        );
      case "spotify":
        return (
          <>
            {cardHeader("IN YOUR ELEMENT", "Spotify")}
            <div className="music-info">
              <button
                className="album-art"
                aria-label="Open album details"
                onClick={() => setModal("spotify")}
              >
                <span className="album-sun" />
                <span className="album-horizon" />
                <small>MARCONI UNION</small>
                <span className="album-caption">WEIGHTLESS</span>
              </button>
              <div className="track-info">
                <div className="playing-label">
                  <span className={`visualizer ${!playing ? "paused" : ""}`}>
                    {[1, 2, 3, 4].map((x) => (
                      <i key={x} />
                    ))}
                  </span>
                  {playing ? "NOW PLAYING" : "PAUSED"}
                </div>
                <h2>{track.title}</h2>
                <p>{track.artist}</p>
                <span className="album-name">{track.album}</span>
              </div>
            </div>
            <div className="music-progress">
              <input
                aria-label="Playback position"
                type="range"
                min="0"
                max={track.duration}
                value={progress}
                onChange={(e) => setProgress(Number(e.target.value))}
                style={{ "--progress": `${(progress / track.duration) * 100}%` } as CSSProperties}
              />
              <div>
                <span>{time(progress)}</span>
                <span>{time(track.duration)}</span>
              </div>
            </div>
            <div className="player-controls">
              <button
                className={`icon-button ${shuffle ? "accent" : ""}`}
                aria-label="Shuffle"
                aria-pressed={shuffle}
                onClick={() => {
                  setShuffle(!shuffle);
                  if (!shuffle) nextTrack(1);
                }}
              >
                <Icon name="shuffle" size={17} />
              </button>
              <div>
                <button
                  className="icon-button"
                  aria-label="Previous track"
                  onClick={() => nextTrack(-1)}
                >
                  <Icon name="previous" size={18} />
                </button>
                <button
                  className="play-button"
                  aria-label={playing ? "Pause" : "Play"}
                  onClick={() => {
                    setPlaying(!playing);
                    tick();
                  }}
                >
                  <Icon name={playing ? "pause" : "play"} size={23} />
                </button>
                <button
                  className="icon-button"
                  aria-label="Next track"
                  onClick={() => nextTrack(1)}
                >
                  <Icon name="next" size={18} />
                </button>
              </div>
              <button
                className={`icon-button ${repeat ? "accent" : ""}`}
                aria-label="Repeat"
                aria-pressed={repeat}
                onClick={() => setRepeat(!repeat)}
              >
                <Icon name="repeat" size={17} />
              </button>
            </div>
            <div className="device-line">
              <Icon name="headphones" size={13} />
              <span>Listening on MacBook Pro</span>
              <span className="live-dot" />
            </div>
          </>
        );
      case "weather":
        return (
          <>
            <div className="card-heading">
              <span className="eyebrow">
                <Icon name="location" size={13} />
                SAN FRANCISCO
              </span>
              <span className="muted weather-date">TUE, OCT 24</span>
            </div>
            <div className="weather-main">
              <div>
                <span className="temperature">
                  18<span>°</span>
                </span>
                <p>Mostly sunny</p>
              </div>
              <div className="weather-illustration">
                <div className="weather-sun" />
                <div className="weather-cloud" />
              </div>
            </div>
            <div className="weather-bottom">
              <span>
                H: 21° <span className="muted">L: 14°</span>
              </span>
              <span className="weather-air">
                <span className="live-dot" />
                Good air quality
              </span>
            </div>
          </>
        );
      case "social":
        return (
          <>
            {cardHeader("ON YOUR RADAR", "X")}
            <div className="trend-label">
              <span className="trend-icon">↗</span>Trending in design
            </div>
            <button className="card-title-button" onClick={() => setModal("social")}>
              <h2 className="trend-title">Less, but better.</h2>
            </button>
            <p className="social-description">
              The design community is rethinking what it means to build with intention.
            </p>
            <div className="social-footer">
              <span className="topic-pill">#DesignThinking</span>
              <span className="muted">2.4k posts</span>
              <button
                className="icon-button"
                aria-label="View trending topic"
                onClick={() => setModal("social")}
              >
                <Icon name="arrow" size={18} />
              </button>
            </div>
          </>
        );
      case "instagram":
        return (
          <>
            <div className="instagram-photo" style={{ backgroundImage: `url("${photo}")` }}>
              <div className="photo-top">
                <span className="photo-label">
                  <Brand name="Instagram" size={15} />A LITTLE PERSPECTIVE
                </span>
                <button
                  className="glass-button"
                  aria-label="View photo"
                  onClick={() => setModal("instagram")}
                >
                  <Icon name="external" size={15} />
                </button>
              </div>
              <div className="photo-caption">
                <span className="photo-location">
                  <Icon name="location" size={12} />
                  Lago di Braies, Italy
                </span>
                <h2>
                  Somewhere
                  <br />
                  between the noise.
                </h2>
              </div>
            </div>
            <div className="instagram-bottom">
              <div className="creator-avatar">a</div>
              <div className="creator">
                <strong>
                  alex.wanders <span className="verified">✓</span>
                </strong>
                <span>Finding the quieter moments.</span>
              </div>
              <button
                className={`icon-button like-button ${liked ? "liked" : ""}`}
                aria-label={liked ? "Unlike photo" : "Like photo"}
                aria-pressed={liked}
                onClick={() => {
                  setLiked(!liked);
                  tick();
                }}
              >
                <Icon name="heart" size={21} />
              </button>
            </div>
            <div className="instagram-meta">
              <span>
                {liked ? "1,285" : "1,284"} likes <span>·</span> 2 hours ago
              </span>
              <button onClick={() => setModal("instagram")}>
                View post <Icon name="arrow" size={14} />
              </button>
            </div>
          </>
        );
      case "mail":
        return (
          <>
            {cardHeader("A LITTLE LESS IN YOUR INBOX", "Microsoft")}
            <div className="mail-title">
              <h2>
                All caught up.<span>Almost.</span>
              </h2>
              <div className="mail-illustration">
                <Icon name="mail" size={31} />
                <span>2</span>
              </div>
            </div>
            <button className="email-preview" onClick={() => setModal("mail")}>
              <span className="email-dot" />
              <span>
                <strong>Sarah from Linear</strong>
                <span>Your weekly workspace digest</span>
              </span>
              <small>9:24 AM</small>
              <Icon name="chevron" size={15} />
            </button>
            <button className="text-link" onClick={() => setModal("mail")}>
              2 emails worth your time
              <Icon name="arrow" size={16} />
            </button>
          </>
        );
      case "tasks":
        return (
          <>
            {cardHeader("MAKE ROOM FOR WHAT MATTERS", "Microsoft")}
            <div className="tasks-title">
              <h2>A little focus.</h2>
              <span>{tasks.filter(Boolean).length}/3</span>
            </div>
            <div className="task-list">
              {[
                "Review the new onboarding flow",
                "Share moodboard with the team",
                "Make time for a walk",
              ].map((task, i) => (
                <label className={`task ${tasks[i] ? "task-done" : ""}`} key={task}>
                  <input
                    type="checkbox"
                    checked={tasks[i]}
                    onChange={() => {
                      setTasks((t) => t.map((x, n) => (n === i ? !x : x)));
                      tick();
                    }}
                  />
                  <span className="custom-checkbox">
                    {tasks[i] && <Icon name="check" size={12} />}
                  </span>
                  <span>{task}</span>
                  {i === 0 && <span className="task-badge">Today</span>}
                </label>
              ))}
            </div>
            <div className="task-footer">
              <span className="muted">Microsoft To Do</span>
              <Icon name="check" size={14} />
            </div>
          </>
        );
      default:
        return null;
    }
  }

  return (
    <div className="app-shell" style={{ "--accent": accent } as CSSProperties}>
      <aside className="sidebar">
        <a
          className="wordmark"
          href="#"
          onClick={(e) => {
            e.preventDefault();
            navigate("Hub");
          }}
        >
          <span className="logo-mark">
            <i />
            <i />
            <i />
          </span>
          NOUS<span className="wordmark-dot">.</span>
        </a>
        <div className="workspace-label">YOUR EVERYDAY, CONNECTED</div>
        <nav className="main-nav" aria-label="Main navigation">
          {(["Hub", "Services", "Search", "Settings"] as const).map((name, i) => (
            <button
              key={name}
              className={`nav-item ${page === name ? "nav-active" : ""}`}
              onClick={() => navigate(name)}
            >
              <span className="nav-icon">
                <Icon name={(["hub", "services", "search", "settings"] as IconName[])[i]} />
              </span>
              <span>{name}</span>
              {name === "Hub" && (
                <span className="nav-count">
                  {cards.filter((id) => connected.includes(cardServices[id])).length}
                </span>
              )}
              {name === "Services" && <span className="nav-service-dot" />}
            </button>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <div className="connected-summary">
            <span className="connection-orbit">
              <Icon name="services" size={18} />
              <span />
            </span>
            <div>
              <strong>Better, together.</strong>
              <span>{connected.length} services in your orbit</span>
            </div>
          </div>
          <div className="sidebar-divider" />
          <button className="profile-button" onClick={() => setModal("profile")}>
            <span className="profile-avatar">
              JD
              <span />
            </span>
            <span>
              <strong>Jamie Davis</strong>
              <span>Your personal space</span>
            </span>
            <Icon name="chevron" size={16} />
          </button>
        </div>
        <div className="sidebar-version">
          <span>NOUS / PERSONAL OS</span>
          <span>V. 1.0</span>
        </div>
      </aside>
      <main
        className="main-content"
        onTouchStart={(e) => {
          if (window.scrollY <= 0) pullStart.current = e.touches[0].clientY;
        }}
        onTouchEnd={(e) => {
          if (
            pullStart.current !== null &&
            e.changedTouches[0].clientY - pullStart.current > 100 &&
            page === "Hub"
          )
            refresh();
          pullStart.current = null;
        }}
      >
        <header className="topbar">
          <div className="breadcrumb">
            Your space <span>/</span>{" "}
            <strong>{page === "Hub" ? "The daily overview" : page}</strong>
          </div>
          <div className="topbar-actions">
            <span className="today-date">
              <Icon name="calendar" size={15} />
              Tuesday, October 24
            </span>
            <div className="topbar-divider" />
            <button
              className="icon-button notification-button"
              aria-label="Notifications"
              onClick={() => setModal("notifications")}
            >
              <Icon name="bell" size={20} />
              <i />
            </button>
            <button
              className="topbar-avatar"
              aria-label="Your profile"
              onClick={() => setModal("profile")}
            >
              JD
            </button>
          </div>
        </header>
        {page === "Hub" ? (
          <>
            <section className="greeting">
              <div>
                <div className="greeting-eyebrow">
                  <Icon name="sun" size={16} />
                  <span>A LITTLE CLARITY FOR YOUR DAY</span>
                </div>
                <h1>
                  Good morning, Jamie<span>.</span>
                </h1>
                <p>Your world, thoughtfully brought together.</p>
              </div>
              <button
                className="outline-button customize-button"
                onClick={() => {
                  setCustomizing(!customizing);
                  tick();
                }}
              >
                <Icon name={customizing ? "check" : "tune"} size={17} />
                {customizing ? "Done editing" : "Customize hub"}
              </button>
            </section>
            <section className="daily-brief">
              <div className="brief-icon">
                <Icon name="spark" size={19} />
              </div>
              <p>
                A little ahead of the day.
                <span>
                  {" "}
                  You have <strong>3 meetings</strong>, a clear afternoon, and a good soundtrack.
                </span>
              </p>
              <button
                aria-label="Read daily briefing"
                className="icon-button"
                onClick={() => setModal("brief")}
              >
                <Icon name="arrow" size={19} />
              </button>
            </section>
            <div className="feed-toolbar">
              <div className="filter-tabs" aria-label="Filter hub">
                {["For you", "Work", "Music", "Social"].map((f) => (
                  <button
                    key={f}
                    className={filter === f ? "filter-active" : ""}
                    aria-pressed={filter === f}
                    onClick={() => setFilter(f)}
                  >
                    {f === "For you" && <Icon name="hub" size={14} />}
                    {f}
                  </button>
                ))}
              </div>
              <div className="sync-label">
                <span className="live-dot" />
                <span>All in sync</span>
                <span className="sync-separator">·</span>
                <span className="sync-time">{lastSync}</span>
                <button
                  className={`icon-button ${refreshing ? "spinning" : ""}`}
                  aria-label="Refresh hub"
                  disabled={refreshing}
                  onClick={refresh}
                >
                  <Icon name="refresh" size={15} />
                </button>
              </div>
            </div>
            {customizing && (
              <div className="customize-banner">
                <span>Make this space yours. Use the arrows to reorder, or hide a card.</span>
                <button
                  onClick={() => {
                    setCards(initialCards);
                    setReordered(false);
                    notify("All cards restored");
                  }}
                >
                  Restore all
                </button>
              </div>
            )}
            <section
              className={`widget-grid ${customizing ? "editing-grid" : ""} ${filter !== "For you" || reordered ? "filtered-grid" : ""}`}
              aria-label="Your personalized feed"
              aria-busy={refreshing}
            >
              {filtered.map((id) => (
                <article
                  key={id}
                  className={`widget widget-${id} ${refreshing ? "is-loading" : ""}`}
                  style={customizing ? { order: cards.indexOf(id) } : undefined}
                  onPointerDown={(e) => {
                    if ((e.target as HTMLElement).closest("button,input,label")) return;
                    touchStart.current = { x: e.clientX, y: e.clientY };
                    holdTimer.current = setTimeout(() => {
                      setCustomizing(true);
                      tick();
                    }, 650);
                  }}
                  onPointerMove={(e) => {
                    if (
                      Math.abs(e.clientX - touchStart.current.x) > 15 ||
                      Math.abs(e.clientY - touchStart.current.y) > 15
                    ) {
                      if (holdTimer.current) clearTimeout(holdTimer.current);
                    }
                  }}
                  onPointerUp={(e) => {
                    if (holdTimer.current) clearTimeout(holdTimer.current);
                    if (
                      e.pointerType === "touch" &&
                      !(e.target as HTMLElement).closest("button,input,label") &&
                      Math.abs(e.clientX - touchStart.current.x) > 110 &&
                      Math.abs(e.clientY - touchStart.current.y) < 60
                    )
                      dismiss(id);
                  }}
                  onPointerCancel={() => {
                    if (holdTimer.current) clearTimeout(holdTimer.current);
                  }}
                >
                  {customizing && (
                    <div className="widget-edit">
                      <span>{id}</span>
                      <button aria-label={`Move ${id} earlier`} onClick={() => move(id, -1)}>
                        ←
                      </button>
                      <button aria-label={`Move ${id} later`} onClick={() => move(id, 1)}>
                        →
                      </button>
                      <button aria-label={`Hide ${id}`} onClick={() => dismiss(id)}>
                        <Icon name="close" size={14} />
                      </button>
                    </div>
                  )}
                  {renderCard(id)}
                  {refreshing && (
                    <div className="skeleton" aria-label={`Refreshing ${id}`}>
                      <i />
                      <i />
                      <i />
                      <i />
                    </div>
                  )}
                </article>
              ))}
              {!filtered.length && (
                <div className="empty-state">
                  <Icon name="services" size={32} />
                  <h2>A little room for more.</h2>
                  <p>Enable a service in Services or restore your hidden cards.</p>
                  <button
                    className="primary-button"
                    onClick={() => {
                      setConnected(services);
                      setCards(initialCards);
                      setReordered(false);
                      setFilter("For you");
                    }}
                  >
                    Restore demo hub
                  </button>
                </div>
              )}
            </section>
            <footer className="hub-footer">
              <span className="footer-spark">
                <Icon name="spark" size={13} />
                Less noise. More you.
              </span>
              <span>A quieter corner of your digital world.</span>
              <span className="demo-label">INTERACTIVE PREVIEW</span>
            </footer>
          </>
        ) : page === "Services" ? (
          <section className="secondary-page">
            <div className="greeting-eyebrow">
              <Icon name="services" size={16} />
              YOUR DIGITAL ORBIT
            </div>
            <h1>
              Better, together<span>.</span>
            </h1>
            <p className="page-intro">Your favorite services. One thoughtful space.</p>
            <div className="info-banner">
              <Icon name="spark" size={18} />
              <span>
                This is your demo orbit. Toggle services to preview how they shape your hub. No
                accounts are connected.
              </span>
            </div>
            <div className="service-grid">
              {services.map((name) => (
                <article className="service-card" key={name}>
                  <div className={`service-brand brand-${name.toLowerCase()}`}>
                    <Brand name={name} size={30} />
                  </div>
                  <h2>{name}</h2>
                  <p>
                    {
                      {
                        Google: "Your calendar, a clearer day, and what’s coming next.",
                        Microsoft: "A little less inbox. A little more getting things done.",
                        Spotify: "A soundtrack for every part of your day.",
                        X: "The conversations and ideas worth your attention.",
                        Instagram: "A fresh perspective from the people you follow.",
                      }[name]
                    }
                  </p>
                  <div>
                    <span>
                      <i className={connected.includes(name) ? "live-dot" : "offline-dot"} />
                      {connected.includes(name) ? "Enabled in preview" : "Not in your hub"}
                    </span>
                    <button
                      className={`toggle ${connected.includes(name) ? "toggle-on" : ""}`}
                      role="switch"
                      aria-checked={connected.includes(name)}
                      aria-label={`${name} preview`}
                      onClick={() => toggleService(name)}
                    >
                      <span />
                    </button>
                  </div>
                </article>
              ))}
            </div>
          </section>
        ) : page === "Search" ? (
          <section className="secondary-page">
            <div className="greeting-eyebrow">
              <Icon name="search" size={16} />
              LESS LOOKING, MORE FINDING
            </div>
            <h1>
              It’s all right here<span>.</span>
            </h1>
            <p className="page-intro">Find a moment, a meeting, or a little inspiration.</p>
            <div className="search-box">
              <Icon name="search" size={23} />
              <input
                autoFocus
                placeholder="Search your world..."
                aria-label="Search your hub"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
              />
              {query && (
                <button
                  className="icon-button"
                  aria-label="Clear search"
                  onClick={() => setQuery("")}
                >
                  <Icon name="close" />
                </button>
              )}
            </div>
            <div className="search-heading">
              {query ? "SEARCH RESULTS" : "A FEW THINGS TO COME BACK TO"}
            </div>
            <div className="search-results">
              {searchResults.map((item) => (
                <button className="search-result" key={item.id} onClick={() => setModal(item.id)}>
                  <span className="result-brand">
                    <Brand name={cardServices[item.id]} />
                  </span>
                  <span>
                    <strong>{item.title}</strong>
                    <span>{item.sub}</span>
                  </span>
                  <Icon name="arrow" />
                </button>
              ))}
            </div>
            {searchResults.length === 0 && (
              <p className="search-empty">
                Nothing here just yet. Try “design”, “Spotify”, or “calendar”.
              </p>
            )}
          </section>
        ) : (
          <section className="secondary-page">
            <div className="greeting-eyebrow">
              <Icon name="tune" size={16} />
              ON YOUR TERMS
            </div>
            <h1>
              A space that feels like you<span>.</span>
            </h1>
            <p className="page-intro">A few little things that make a big difference.</p>
            <div className="settings-panel">
              <div className="settings-row">
                <div>
                  <h3>Your color, your calm.</h3>
                  <p>A subtle accent throughout your space.</p>
                </div>
                <div className="color-options">
                  {["#c3f0d4", "#d5c8f4", "#bddbfa", "#f3c9ac"].map((c) => (
                    <button
                      key={c}
                      style={{ background: c }}
                      className={accent === c ? "color-selected" : ""}
                      aria-label={`Use ${c} accent`}
                      aria-pressed={accent === c}
                      onClick={() => setAccent(c)}
                    >
                      {accent === c && <Icon name="check" size={17} />}
                    </button>
                  ))}
                </div>
              </div>
              <div className="settings-row">
                <div>
                  <h3>A little feedback</h3>
                  <p>Subtle haptic ticks on supported devices.</p>
                </div>
                <button
                  className={`toggle ${haptics ? "toggle-on" : ""}`}
                  role="switch"
                  aria-checked={haptics}
                  aria-label="Haptic feedback"
                  onClick={() => setHaptics(!haptics)}
                >
                  <span />
                </button>
              </div>
              <div className="settings-row">
                <div>
                  <h3>Your layout</h3>
                  <p>Bring back hidden cards and the original arrangement.</p>
                </div>
                <button
                  className="outline-button"
                  onClick={() => {
                    setCards(initialCards);
                    setReordered(false);
                    notify("Your original layout is restored");
                  }}
                >
                  Reset layout
                </button>
              </div>
              <div className="settings-row">
                <div>
                  <h3>About this space</h3>
                  <p>NOUS 1.0 · Interactive concept preview</p>
                </div>
                <span className="demo-label">MADE FOR A LITTLE CLARITY</span>
              </div>
            </div>
            <p className="settings-note">
              This preview uses sample content. Preferences and playback are held for this session
              only.
            </p>
          </section>
        )}
      </main>
      <nav className="mobile-nav" aria-label="Mobile navigation">
        {["Hub", "Services", "Search", "Settings"].map((name, i) => (
          <button
            key={name}
            className={page === name ? "mobile-active" : ""}
            onClick={() => navigate(name)}
          >
            <span>
              <Icon name={(["hub", "services", "search", "settings"] as IconName[])[i]} size={21} />
            </span>
            {name}
          </button>
        ))}
      </nav>
      {toast && (
        <div className="toast" role="status">
          <Icon name="check" size={18} />
          {toast}
          <button aria-label="Dismiss message" onClick={() => setToast("")}>
            <Icon name="close" size={16} />
          </button>
        </div>
      )}
      <dialog
        ref={dialog}
        className="detail-dialog"
        onCancel={() => setModal(null)}
        onClick={(e) => {
          if (e.target === e.currentTarget) setModal(null);
        }}
      >
        <div className="dialog-inner">
          <button
            className="dialog-close icon-button"
            aria-label="Close details"
            onClick={() => setModal(null)}
          >
            <Icon name="close" />
          </button>
          {modal === "calendar" ? (
            <>
              <div className="modal-brand">
                <Brand name="Google" />
                GOOGLE CALENDAR
              </div>
              <span className="soon-pill">Today · 10:00–11:00 AM</span>
              <h2>Design, meet possibility.</h2>
              <p>
                Weekly product design sync. A little time to share progress, explore new ideas, and
                align on what comes next.
              </p>
              <div className="detail-inset">
                <Icon name="video" />
                <div>
                  <strong>Google Meet</strong>
                  <span>Jamie, Alex, Maya, Jordan +3</span>
                </div>
              </div>
              <div className="meeting-agenda">
                <h3>On the agenda</h3>
                <p>01 &nbsp; Onboarding explorations</p>
                <p>02 &nbsp; Design system updates</p>
                <p>03 &nbsp; Next steps & open questions</p>
              </div>
              <button
                className="primary-button"
                onClick={() => {
                  setJoined(!joined);
                  notify(joined ? "You left the demo meeting" : "You joined the demo meeting room");
                }}
              >
                <Icon name={joined ? "logout" : "video"} size={18} />
                {joined ? "Leave demo room" : "Enter demo meeting"}
              </button>
              <small className="modal-disclaimer">
                Preview only. No real meeting connection is made.
              </small>
            </>
          ) : modal === "spotify" ? (
            <>
              <div className="modal-brand">
                <Brand name="Spotify" />
                YOUR SOUNDTRACK
              </div>
              <div className="large-album">
                <span>MARCONI UNION</span>
                <strong>WEIGHTLESS</strong>
              </div>
              <h2>{track.title}</h2>
              <p>
                {track.artist} · {track.album}
              </p>
              <button className="primary-button" onClick={() => setPlaying(!playing)}>
                <Icon name={playing ? "pause" : "play"} />
                {playing ? "Pause demo playback" : "Resume demo playback"}
              </button>
              <small className="modal-disclaimer">Simulated playback. No audio is streamed.</small>
            </>
          ) : modal === "instagram" ? (
            <>
              <img
                className="modal-photo"
                src={photo}
                alt="Wooden boats on the turquoise waters of Lago di Braies beneath the Dolomite mountains"
              />
              <div className="modal-brand">
                <Brand name="Instagram" />
                ALEX.WANDERS
              </div>
              <h2>Somewhere between the noise.</h2>
              <p>
                Finding the quieter moments. A morning in the Dolomites, with nowhere else to be.
              </p>
              <p className="photo-credit">Photography by Pietro De Grandi on Unsplash.</p>
              <div className="modal-photo-actions">
                <button className="outline-button" onClick={() => setLiked(!liked)}>
                  <Icon name="heart" />
                  {liked ? "Liked · 1,285" : "Like · 1,284"}
                </button>
                <button className="outline-button" onClick={() => setSaved(!saved)}>
                  <Icon name={saved ? "check" : "plus"} />
                  {saved ? "Saved" : "Save moment"}
                </button>
              </div>
            </>
          ) : modal === "social" ? (
            <>
              <div className="modal-brand">
                <Brand name="X" />
                TRENDING IN DESIGN
              </div>
              <h2>Less, but better.</h2>
              <p>The design community is rethinking what it means to build with intention.</p>
              <div className="detail-inset quote">
                “The best interfaces don’t demand your attention. They give you a little of it
                back.”
              </div>
              <p>
                From quieter notifications to more purposeful products, a thoughtful approach is
                finding its moment.
              </p>
              <span className="topic-pill">#DesignThinking · 2.4k posts</span>
              <small className="modal-disclaimer">
                Sample conversation curated for this preview.
              </small>
            </>
          ) : modal === "mail" ? (
            <>
              <div className="modal-brand">
                <Brand name="Microsoft" />
                YOUR INBOX, CONSIDERED
              </div>
              <h2>Just the important bits.</h2>
              {["Sarah from Linear", "Alex Morgan"].map((sender, i) => (
                <div className="email-detail" key={sender}>
                  <strong>{sender}</strong>
                  <small>Today · {i ? "8:45" : "9:24"} AM</small>
                  <h3>{i ? "A few thoughts before our 1:1" : "Your weekly workspace digest"}</h3>
                  <p>
                    {i
                      ? "Looking forward to catching up this afternoon. I’ve added a few ideas to our shared doc — no prep needed."
                      : "A productive week, thoughtfully wrapped up. The onboarding project is moving along, with 12 issues completed and the new designs ready for review."}
                  </p>
                </div>
              ))}
            </>
          ) : modal === "brief" ? (
            <>
              <div className="modal-brand">
                <Icon name="spark" />
                YOUR DAILY BRIEF
              </div>
              <h2>A little ahead of the day.</h2>
              <p>Tuesday, October 24. There’s room to do good work today.</p>
              <div className="brief-detail">
                <strong>10:00 AM</strong>
                <span>Weekly product design sync</span>
                <strong>11:30 AM</strong>
                <span>Product team check-in · Microsoft Teams</span>
                <strong>2:30 PM</strong>
                <span>1:1 with Alex</span>
              </div>
              <div className="detail-inset">
                <Icon name="sun" />
                <p>18° and mostly sunny. A lovely day for that afternoon walk.</p>
              </div>
            </>
          ) : modal === "notifications" ? (
            <>
              <div className="modal-brand">
                <Icon name="bell" />A GENTLE HEADS-UP
              </div>
              <h2>Only what matters.</h2>
              <div className="notification-item">
                <Brand name="Google" />
                <div>
                  <strong>Your next meeting is coming up</strong>
                  <p>Design, meet possibility. · In 12 minutes</p>
                  <button className="text-link" onClick={() => setModal("calendar")}>
                    See meeting
                    <Icon name="arrow" size={15} />
                  </button>
                </div>
              </div>
              <div className="notification-item">
                <Brand name="Microsoft" />
                <div>
                  <strong>2 emails worth your time</strong>
                  <p>A workspace digest and a note from Alex.</p>
                  <button className="text-link" onClick={() => setModal("mail")}>
                    Take a look
                    <Icon name="arrow" size={15} />
                  </button>
                </div>
              </div>
            </>
          ) : modal === "profile" ? (
            <>
              <div className="profile-avatar modal-avatar">JD</div>
              <h2>Your personal space.</h2>
              <p>
                Jamie Davis
                <br />
                jamie.davis@example.com
              </p>
              <div className="detail-inset">
                <Icon name="services" />
                <p>
                  {connected.length} services in your demo orbit. A little less scattered, a lot
                  more connected.
                </p>
              </div>
              <button
                className="primary-button"
                onClick={() => {
                  setModal(null);
                  navigate("Settings");
                }}
              >
                <Icon name="settings" size={18} />
                Make yourself at home
              </button>
              <small className="modal-disclaimer">
                Sample profile · No personal account data is stored.
              </small>
            </>
          ) : null}
        </div>
      </dialog>
    </div>
  );
}
