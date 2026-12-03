package server

import (
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"douyin/internal/bili"
	"douyin/internal/dy"
	"douyin/internal/hg"
)

type Server struct {
	mu       sync.Mutex
	filesDir string
	cacheDir string
	token    string
	port     int
	ln       net.Listener
	httpSrv  *http.Server

	dyMu   sync.Mutex
	dyCli  *dy.Client
	hgMu   sync.Mutex
	hgCli  *hg.Client
	biliMu sync.Mutex
	bili   *bili.Client

	streams *streamRegistry
	pagers  *pagerStore
	history *historyStore
}

var (
	globalMu  sync.Mutex
	globalSrv *Server
)

// Start boots the localhost HTTP API and media proxy server once per process.
func Start(filesDir, cacheDir string) (int, string, error) {
	globalMu.Lock()
	defer globalMu.Unlock()

	if globalSrv != nil {
		return globalSrv.port, globalSrv.token, nil
	}

	if err := configureDirs(filesDir, cacheDir); err != nil {
		return 0, "", err
	}

	tok, err := randomHex(24)
	if err != nil {
		return 0, "", err
	}

	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return 0, "", fmt.Errorf("server listen: %w", err)
	}
	tcpAddr, ok := ln.Addr().(*net.TCPAddr)
	if !ok {
		_ = ln.Close()
		return 0, "", errors.New("server: unexpected listener address")
	}

	s := &Server{
		filesDir: filesDir,
		cacheDir: cacheDir,
		token:    tok,
		port:     tcpAddr.Port,
		ln:       ln,
		streams:  newStreamRegistry(16),
		pagers:   newPagerStore(),
		history:  newHistoryStore(filepath.Join(filesDir, "hub", "history.json")),
	}

	mux := http.NewServeMux()
	s.registerRoutes(mux)

	s.httpSrv = &http.Server{
		Handler:           s.authMiddleware(mux),
		ReadHeaderTimeout: 15 * time.Second,
	}

	go func() {
		_ = s.httpSrv.Serve(ln)
	}()

	globalSrv = s
	return s.port, s.token, nil
}

// Stop tears down the running server and active stream routes.
func Stop() {
	globalMu.Lock()
	s := globalSrv
	globalSrv = nil
	globalMu.Unlock()
	if s == nil {
		return
	}
	if s.streams != nil {
		s.streams.releaseAll()
	}
	if s.httpSrv != nil {
		_ = s.httpSrv.Close()
	}
}

func configureDirs(filesDir, cacheDir string) error {
	if filesDir == "" {
		return errors.New("filesDir is required")
	}
	if cacheDir == "" {
		cacheDir = filepath.Join(filesDir, "cache")
	}
	cfgDir := filepath.Join(filesDir, "config")
	for _, dir := range []string{
		filesDir,
		cacheDir,
		cfgDir,
		filepath.Join(cfgDir, "Douyin"),
		filepath.Join(filesDir, "hg"),
		filepath.Join(filesDir, "bili"),
		filepath.Join(filesDir, "hub"),
	} {
		if err := os.MkdirAll(dir, 0o755); err != nil {
			return err
		}
	}
	_ = os.Setenv("HOME", filesDir)
	_ = os.Setenv("XDG_CONFIG_HOME", cfgDir)
	_ = os.Setenv("XDG_CACHE_HOME", cacheDir)
	_ = os.Setenv("TMPDIR", cacheDir)
	return nil
}

func randomHex(nBytes int) (string, error) {
	buf := make([]byte, nBytes)
	if _, err := rand.Read(buf); err != nil {
		return "", err
	}
	return hex.EncodeToString(buf), nil
}

func (s *Server) authMiddleware(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if strings.HasPrefix(r.URL.Path, "/api/") {
			tok := r.Header.Get("X-Core-Token")
			if r.URL.Path == "/api/image" && tok == "" {
				tok = r.URL.Query().Get("token")
			}
			if tok != s.token {
				writeError(w, http.StatusUnauthorized, errors.New("unauthorized"))
				return
			}
		}
		next.ServeHTTP(w, r)
	})
}

func (s *Server) registerRoutes(mux *http.ServeMux) {
	mux.HandleFunc("/api/health", s.handleHealth)
	mux.HandleFunc("/api/image", s.handleImage)
	mux.HandleFunc("/api/stream/release", s.handleStreamRelease)

	// Douyin
	mux.HandleFunc("/api/dy/feed", s.handleDyFeed)
	mux.HandleFunc("/api/dy/picks", s.handleDyPicks)
	mux.HandleFunc("/api/dy/search", s.handleDySearch)
	mux.HandleFunc("/api/dy/hot", s.handleDyHot)
	mux.HandleFunc("/api/dy/video", s.handleDyVideo)
	mux.HandleFunc("/api/dy/play", s.handleDyPlay)
	mux.HandleFunc("/api/dy/comments", s.handleDyComments)
	mux.HandleFunc("/api/dy/replies", s.handleDyReplies)
	mux.HandleFunc("/api/dy/danmaku", s.handleDyDanmaku)
	mux.HandleFunc("/api/dy/live/list", s.handleDyLiveList)
	mux.HandleFunc("/api/dy/live/play", s.handleDyLivePlay)
	mux.HandleFunc("/api/dy/user", s.handleDyUser)
	mux.HandleFunc("/api/dy/self", s.handleDySelf)
	mux.HandleFunc("/api/dy/cookies", s.handleDyCookies)

	// Hongguo
	mux.HandleFunc("/api/hg/discover", s.handleHgDiscover)
	mux.HandleFunc("/api/hg/rank", s.handleHgRank)
	mux.HandleFunc("/api/hg/search", s.handleHgSearch)
	mux.HandleFunc("/api/hg/hot", s.handleHgHot)
	mux.HandleFunc("/api/hg/series", s.handleHgSeries)
	mux.HandleFunc("/api/hg/play", s.handleHgPlay)
	mux.HandleFunc("/api/hg/comments", s.handleHgComments)
	mux.HandleFunc("/api/hg/danmaku", s.handleHgDanmaku)

	// Bilibili
	mux.HandleFunc("/api/bili/partitions", s.handleBiliPartitions)
	mux.HandleFunc("/api/bili/recommend", s.handleBiliRecommend)
	mux.HandleFunc("/api/bili/region", s.handleBiliRegion)
	mux.HandleFunc("/api/bili/popular", s.handleBiliPopular)
	mux.HandleFunc("/api/bili/ranking", s.handleBiliRanking)
	mux.HandleFunc("/api/bili/search", s.handleBiliSearch)
	mux.HandleFunc("/api/bili/hot", s.handleBiliHot)
	mux.HandleFunc("/api/bili/detail", s.handleBiliDetail)
	mux.HandleFunc("/api/bili/play", s.handleBiliPlay)
	mux.HandleFunc("/api/bili/danmaku", s.handleBiliDanmaku)
	mux.HandleFunc("/api/bili/comments", s.handleBiliComments)
	mux.HandleFunc("/api/bili/replies", s.handleBiliReplies)
	mux.HandleFunc("/api/bili/auth/status", s.handleBiliAuthStatus)
	mux.HandleFunc("/api/bili/auth/qr", s.handleBiliAuthQR)
	mux.HandleFunc("/api/bili/auth/poll", s.handleBiliAuthPoll)
	mux.HandleFunc("/api/bili/auth/logout", s.handleBiliAuthLogout)
	mux.HandleFunc("/api/bili/interact", s.handleBiliInteract)
	mux.HandleFunc("/api/bili/live/recommend", s.handleBiliLiveRecommend)
	mux.HandleFunc("/api/bili/live/play", s.handleBiliLivePlay)

	// Hub
	mux.HandleFunc("/api/hub/history", s.handleHubHistory)
	mux.HandleFunc("/api/hub/search", s.handleHubSearch)
}

func (s *Server) getDy() (*dy.Client, error) {
	s.dyMu.Lock()
	defer s.dyMu.Unlock()
	if s.dyCli != nil {
		return s.dyCli, nil
	}
	c, err := dy.New()
	if err != nil {
		return nil, err
	}
	s.dyCli = c
	return c, nil
}

func (s *Server) getHg() (*hg.Client, error) {
	s.hgMu.Lock()
	defer s.hgMu.Unlock()
	if s.hgCli != nil {
		return s.hgCli, nil
	}
	c, err := hg.New(hg.Config{
		ProfileDir: filepath.Join(s.filesDir, "hg"),
		Direct:     true,
	})
	if err != nil {
		return nil, err
	}
	s.hgCli = c
	return c, nil
}

func (s *Server) getBili() *bili.Client {
	s.biliMu.Lock()
	defer s.biliMu.Unlock()
	if s.bili != nil {
		return s.bili
	}
	s.bili = bili.New(bili.Config{
		ProfileDir: filepath.Join(s.filesDir, "bili"),
		Direct:     true,
		PreferH264: false,
	})
	return s.bili
}

func (s *Server) handleHealth(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, map[string]any{
		"ok":   true,
		"port": s.port,
	})
}

func (s *Server) handleImage(w http.ResponseWriter, r *http.Request) {
	src := r.URL.Query().Get("src")
	rawURL := strings.TrimSpace(r.URL.Query().Get("url"))
	if rawURL == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing url"))
		return
	}
	var (
		data []byte
		err  error
	)
	switch src {
	case "dy", "douyin":
		cli, gerr := s.getDy()
		if gerr != nil {
			writeError(w, http.StatusInternalServerError, gerr)
			return
		}
		data, err = cli.Image(rawURL)
	case "hg", "hongguo":
		cli, gerr := s.getHg()
		if gerr != nil {
			writeError(w, http.StatusInternalServerError, gerr)
			return
		}
		data, err = cli.Image(r.Context(), rawURL)
	case "bili":
		data, err = s.getBili().FetchImage(r.Context(), rawURL)
	default:
		writeError(w, http.StatusBadRequest, fmt.Errorf("unknown image src %q", src))
		return
	}
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	ct := http.DetectContentType(data)
	w.Header().Set("Content-Type", ct)
	w.Header().Set("Cache-Control", "public, max-age=3600")
	w.WriteHeader(http.StatusOK)
	_, _ = w.Write(data)
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(status)
	enc := json.NewEncoder(w)
	enc.SetEscapeHTML(false)
	_ = enc.Encode(v)
}

func writeError(w http.ResponseWriter, status int, err error) {
	if err == nil {
		err = errors.New("unknown error")
	}
	writeJSON(w, status, map[string]any{
		"error": err.Error(),
	})
}

func decodeJSON(r *http.Request, dst any) error {
	defer r.Body.Close()
	return json.NewDecoder(http.MaxBytesReader(nil, r.Body, 4<<20)).Decode(dst)
}
