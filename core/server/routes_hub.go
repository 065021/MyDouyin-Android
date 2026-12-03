package server

import (
	"encoding/json"
	"errors"
	"net/http"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"sync"
	"time"
)

type historyItem struct {
	Source     string `json:"src"`
	ID         string `json:"id"`
	Episode    int    `json:"ep,omitempty"`
	EpisodeID  string `json:"epId,omitempty"`
	CID        int64  `json:"cid,omitempty"`
	Title      string `json:"title,omitempty"`
	Author     string `json:"author,omitempty"`
	Cover      string `json:"cover,omitempty"`
	DurationMs int64  `json:"durMs,omitempty"`
	ProgressMs int64  `json:"posMs,omitempty"`
	WatchedAt  int64  `json:"at,omitempty"`
}

func (h historyItem) key() string {
	return h.Source + ":" + h.ID
}

type historyStore struct {
	mu   sync.Mutex
	path string
}

func newHistoryStore(path string) *historyStore {
	return &historyStore{path: path}
}

func (h *historyStore) list() ([]historyItem, error) {
	h.mu.Lock()
	defer h.mu.Unlock()
	return h.readLocked()
}

func (h *historyStore) readLocked() ([]historyItem, error) {
	raw, err := os.ReadFile(h.path)
	if err != nil {
		if errors.Is(err, os.ErrNotExist) {
			return nil, nil
		}
		return nil, err
	}
	var items []historyItem
	if err := json.Unmarshal(raw, &items); err != nil {
		return nil, nil
	}
	return items, nil
}

func (h *historyStore) writeLocked(items []historyItem) error {
	if err := os.MkdirAll(filepath.Dir(h.path), 0o755); err != nil {
		return err
	}
	raw, err := json.MarshalIndent(items, "", "  ")
	if err != nil {
		return err
	}
	return os.WriteFile(h.path, raw, 0o644)
}

func (h *historyStore) upsert(item historyItem) error {
	if item.Source == "" || item.ID == "" {
		return errors.New("invalid history item")
	}
	if item.WatchedAt == 0 {
		item.WatchedAt = time.Now().UnixMilli()
	}
	h.mu.Lock()
	defer h.mu.Unlock()
	items, err := h.readLocked()
	if err != nil {
		return err
	}
	k := item.key()
	filtered := make([]historyItem, 0, len(items)+1)
	filtered = append(filtered, item)
	for _, existing := range items {
		if existing.key() != k {
			filtered = append(filtered, existing)
		}
		if len(filtered) >= 200 {
			break
		}
	}
	return h.writeLocked(filtered)
}

func (h *historyStore) clear() error {
	h.mu.Lock()
	defer h.mu.Unlock()
	return h.writeLocked(nil)
}

func (s *Server) handleHubHistory(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		items, err := s.history.list()
		if err != nil {
			writeError(w, http.StatusInternalServerError, err)
			return
		}
		if items == nil {
			items = []historyItem{}
		}
		writeJSON(w, http.StatusOK, map[string]any{"items": items})
	case http.MethodPost:
		var item historyItem
		if err := decodeJSON(r, &item); err != nil {
			writeError(w, http.StatusBadRequest, err)
			return
		}
		if err := s.history.upsert(item); err != nil {
			writeError(w, http.StatusBadRequest, err)
			return
		}
		writeJSON(w, http.StatusOK, map[string]any{"ok": true})
	case http.MethodDelete:
		if err := s.history.clear(); err != nil {
			writeError(w, http.StatusInternalServerError, err)
			return
		}
		writeJSON(w, http.StatusOK, map[string]any{"ok": true})
	default:
		writeError(w, http.StatusMethodNotAllowed, errors.New("method not allowed"))
	}
}

func (s *Server) handleHubSearch(w http.ResponseWriter, r *http.Request) {
	q := strings.TrimSpace(r.URL.Query().Get("q"))
	if q == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing q"))
		return
	}
	rawSources := strings.TrimSpace(r.URL.Query().Get("sources"))
	var sources []string
	if rawSources == "" {
		sources = []string{"douyin", "hongguo", "bili"}
	} else {
		for _, part := range strings.Split(rawSources, ",") {
			p := strings.TrimSpace(part)
			if p != "" {
				sources = append(sources, p)
			}
		}
	}

	var (
		wg        sync.WaitGroup
		mu        sync.Mutex
		dyItems   = []dyVideoDTO{}
		hgItems   = []hgSeriesDTO{}
		biliItems = []biliVideoDTO{}
		errs      = map[string]string{}
	)

	if slices.Contains(sources, "douyin") || slices.Contains(sources, "dy") {
		wg.Add(1)
		go func() {
			defer wg.Done()
			cli, err := s.getDy()
			if err != nil {
				mu.Lock()
				errs["douyin"] = err.Error()
				mu.Unlock()
				return
			}
			pg := cli.Search(q)
			list, err := pg()
			mu.Lock()
			if err != nil {
				errs["douyin"] = err.Error()
			} else {
				dyItems = mapDyVideos(list)
			}
			mu.Unlock()
		}()
	}

	if slices.Contains(sources, "hongguo") || slices.Contains(sources, "hg") {
		wg.Add(1)
		go func() {
			defer wg.Done()
			cli, err := s.getHg()
			if err != nil {
				mu.Lock()
				errs["hongguo"] = err.Error()
				mu.Unlock()
				return
			}
			page, err := cli.Search(r.Context(), q, "", nil)
			mu.Lock()
			if err != nil {
				errs["hongguo"] = err.Error()
			} else {
				hgItems = mapHgSeries(page.Items)
			}
			mu.Unlock()
		}()
	}

	if slices.Contains(sources, "bili") {
		wg.Add(1)
		go func() {
			defer wg.Done()
			list, _, err := s.getBili().Search(r.Context(), q, 1)
			mu.Lock()
			if err != nil {
				errs["bili"] = err.Error()
			} else {
				biliItems = mapBiliVideos(list)
			}
			mu.Unlock()
		}()
	}

	wg.Wait()
	writeJSON(w, http.StatusOK, map[string]any{
		"douyin":  dyItems,
		"hongguo": hgItems,
		"bili":    biliItems,
		"errors":  errs,
	})
}
