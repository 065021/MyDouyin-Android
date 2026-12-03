package server

import (
	"errors"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"time"

	"douyin/internal/dy"
	"douyin/internal/media"
)

const douyinChromeUA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"

type pagerStore struct {
	mu     sync.Mutex
	videos map[string]dy.Pager[dy.Video]
	comms  map[string]dy.Pager[dy.Comment]
}

func newPagerStore() *pagerStore {
	return &pagerStore{
		videos: make(map[string]dy.Pager[dy.Video]),
		comms:  make(map[string]dy.Pager[dy.Comment]),
	}
}

func (p *pagerStore) nextVideos(key string, reset bool, factory func() dy.Pager[dy.Video]) ([]dy.Video, error) {
	p.mu.Lock()
	pg := p.videos[key]
	if reset || pg == nil {
		pg = factory()
		p.videos[key] = pg
	}
	p.mu.Unlock()
	return pg()
}

func (p *pagerStore) nextComments(key string, reset bool, factory func() dy.Pager[dy.Comment]) ([]dy.Comment, error) {
	p.mu.Lock()
	pg := p.comms[key]
	if reset || pg == nil {
		pg = factory()
		p.comms[key] = pg
	}
	p.mu.Unlock()
	return pg()
}

type dyVideoDTO struct {
	ID         string          `json:"id"`
	Desc       string          `json:"desc"`
	Author     string          `json:"author"`
	AuthorID   string          `json:"authorId"`
	AuthorUID  string          `json:"authorUid"`
	PlayURL    string          `json:"playUrl"`
	Width      int             `json:"width"`
	Height     int             `json:"height"`
	DurationMs int64           `json:"durationMs"`
	Likes      int             `json:"likes"`
	Comments   int             `json:"comments"`
	Collects   int             `json:"collects"`
	Shares     int             `json:"shares"`
	Cover      string          `json:"cover"`
	Poster     string          `json:"poster"`
	WideCover  string          `json:"wideCover"`
	Avatar     string          `json:"avatar"`
	CreatedAt  int64           `json:"createdAt"`
	IsAlbum    bool            `json:"isAlbum"`
	Album      *dyAlbumDTO     `json:"album,omitempty"`
	IsLive     bool            `json:"isLive"`
	Live       *dyLiveDTO      `json:"live,omitempty"`
	Qualities  []dyQualityDTO  `json:"qualities,omitempty"`
}

type dyAlbumDTO struct {
	Photos     []dyPhotoDTO `json:"photos"`
	MusicURL   string       `json:"musicUrl"`
	MusicTitle string       `json:"musicTitle"`
}

type dyPhotoDTO struct {
	URL          string `json:"url"`
	FallbackURL  string `json:"fallbackUrl"`
	Width        int    `json:"width"`
	Height       int    `json:"height"`
	LiveVideoURL string `json:"liveVideoUrl,omitempty"`
}

type dyLiveDTO struct {
	RoomID         string `json:"roomId"`
	WebRID         string `json:"webRid"`
	HLS            string `json:"hls"`
	DefaultQuality string `json:"defaultQuality"`
	Viewers        string `json:"viewers"`
}

type dyQualityDTO struct {
	Name    string `json:"name"`
	PlayURL string `json:"playUrl"`
	Size    int64  `json:"size"`
}

func mapDyVideos(list []dy.Video) []dyVideoDTO {
	out := make([]dyVideoDTO, 0, len(list))
	for _, v := range list {
		dto := dyVideoDTO{
			ID:         v.ID,
			Desc:       v.Desc,
			Author:     v.Author,
			AuthorID:   v.AuthorID,
			AuthorUID:  v.AuthorUID,
			PlayURL:    v.PlayURL,
			Width:      v.W,
			Height:     v.H,
			DurationMs: v.Duration.Milliseconds(),
			Likes:      v.Likes,
			Comments:   v.Comments,
			Collects:   v.Collects,
			Shares:     v.Shares,
			Cover:      v.Cover,
			Poster:     v.Poster,
			WideCover:  v.WideCover,
			Avatar:     v.Avatar,
			CreatedAt:  v.Created.UnixMilli(),
			IsAlbum:    v.IsAlbum(),
			IsLive:     v.Live != nil,
		}
		if v.Album != nil {
			photos := make([]dyPhotoDTO, 0, len(v.Album.Photos))
			for _, p := range v.Album.Photos {
				photos = append(photos, dyPhotoDTO{
					URL:          p.URL,
					FallbackURL:  p.FallbackURL,
					Width:        p.W,
					Height:       p.H,
					LiveVideoURL: p.LiveVideoURL,
				})
			}
			dto.Album = &dyAlbumDTO{
				Photos:     photos,
				MusicURL:   v.Album.MusicURL,
				MusicTitle: v.Album.MusicTitle,
			}
		}
		if v.Live != nil {
			dto.Live = &dyLiveDTO{
				RoomID:         v.Live.RoomID,
				WebRID:         v.Live.WebRID,
				HLS:            v.Live.HLS,
				DefaultQuality: v.Live.DefaultQuality,
				Viewers:        v.Live.Viewers,
			}
		}
		for _, q := range v.Qualities {
			dto.Qualities = append(dto.Qualities, dyQualityDTO{
				Name:    q.Name,
				PlayURL: q.URL,
				Size:    q.Size,
			})
		}
		out = append(out, dto)
	}
	return out
}

func (s *Server) handleDyFeed(w http.ResponseWriter, r *http.Request) {
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	items, err := cli.Feed()
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items": mapDyVideos(items),
	})
}

func (s *Server) handleDyPicks(w http.ResponseWriter, r *http.Request) {
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	tab, _ := strconv.Atoi(r.URL.Query().Get("tab"))
	reset := r.URL.Query().Get("reset") == "1"
	key := "picks:" + strconv.Itoa(tab)
	items, err := s.pagers.nextVideos(key, reset, func() dy.Pager[dy.Video] {
		return cli.Picks(tab)
	})
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	tabs := make([]map[string]any, 0, len(dy.Tabs))
	for _, t := range dy.Tabs {
		tabs = append(tabs, map[string]any{"id": t.ID, "name": t.Name})
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"tabs":  tabs,
		"items": mapDyVideos(items),
	})
}

func (s *Server) handleDySearch(w http.ResponseWriter, r *http.Request) {
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	q := strings.TrimSpace(r.URL.Query().Get("q"))
	if q == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing q"))
		return
	}
	reset := r.URL.Query().Get("reset") == "1"
	items, err := s.pagers.nextVideos("search:"+q, reset, func() dy.Pager[dy.Video] {
		return cli.Search(q)
	})
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items": mapDyVideos(items),
	})
}

func (s *Server) handleDyHot(w http.ResponseWriter, r *http.Request) {
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	items, err := cli.HotSearch()
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	out := make([]map[string]any, 0, len(items))
	for _, h := range items {
		out = append(out, map[string]any{
			"word":  h.Word,
			"value": h.Value,
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": out})
}

func (s *Server) handleDyVideo(w http.ResponseWriter, r *http.Request) {
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	id := strings.TrimSpace(r.URL.Query().Get("id"))
	if id == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing id"))
		return
	}
	v, err := cli.Video(id)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	mapped := mapDyVideos([]dy.Video{v})
	writeJSON(w, http.StatusOK, map[string]any{"video": mapped[0]})
}

func (s *Server) handleDyPlay(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeError(w, http.StatusMethodNotAllowed, errors.New("method not allowed"))
		return
	}
	var req struct {
		URL string `json:"url"`
		VOD *bool  `json:"vod"`
	}
	if err := decodeJSON(r, &req); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	req.URL = strings.TrimSpace(req.URL)
	if req.URL == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing url"))
		return
	}
	vod := true
	if req.VOD != nil {
		vod = *req.VOD
	}
	opts := media.StreamOptions{
		Headers: map[string]string{
			"Referer":    "https://www.douyin.com/",
			"User-Agent": douyinChromeUA,
		},
	}
	routeID, proxyURL, err := s.streams.register(r.Context(), req.URL, opts, vod)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"routeId":  routeID,
		"proxyUrl": proxyURL,
	})
}

func mapDyComments(list []dy.Comment) []map[string]any {
	out := make([]map[string]any, 0, len(list))
	for _, c := range list {
		pics := make([]string, 0, len(c.Pics))
		for _, p := range c.Pics {
			pics = append(pics, p.Full())
		}
		out = append(out, map[string]any{
			"id":        c.ID,
			"author":    c.Author,
			"authorId":  c.AuthorID,
			"avatar":    c.Avatar,
			"text":      c.Text,
			"place":     c.Place,
			"replyTo":   c.ReplyTo,
			"likes":     c.Likes,
			"replies":   c.Replies,
			"createdAt": c.Time.UnixMilli(),
			"pics":      pics,
		})
	}
	return out
}

func (s *Server) handleDyComments(w http.ResponseWriter, r *http.Request) {
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	id := strings.TrimSpace(r.URL.Query().Get("id"))
	if id == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing id"))
		return
	}
	reset := r.URL.Query().Get("reset") == "1"
	items, err := s.pagers.nextComments("c:"+id, reset, func() dy.Pager[dy.Comment] {
		return cli.Comments(id)
	})
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items":   mapDyComments(items),
		"hasMore": len(items) > 0,
	})
}

func (s *Server) handleDyReplies(w http.ResponseWriter, r *http.Request) {
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	id := strings.TrimSpace(r.URL.Query().Get("id"))
	cid := strings.TrimSpace(r.URL.Query().Get("cid"))
	if id == "" || cid == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing id or cid"))
		return
	}
	reset := r.URL.Query().Get("reset") == "1"
	items, err := s.pagers.nextComments("r:"+id+":"+cid, reset, func() dy.Pager[dy.Comment] {
		return cli.Replies(id, cid)
	})
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items":   mapDyComments(items),
		"hasMore": len(items) > 0,
	})
}

func (s *Server) handleDyDanmaku(w http.ResponseWriter, r *http.Request) {
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	id := strings.TrimSpace(r.URL.Query().Get("id"))
	if id == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing id"))
		return
	}
	durMs, _ := strconv.ParseInt(r.URL.Query().Get("durationMs"), 10, 64)
	if durMs <= 0 {
		durMs = 60000
	}
	dur := time.Duration(durMs) * time.Millisecond
	items, err := cli.Danmaku(id, dur, 0, dur)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	out := make([]map[string]any, 0, len(items))
	for _, d := range items {
		out = append(out, map[string]any{
			"atMs": d.At.Milliseconds(),
			"text": d.Text,
			"mode": 1,
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": out})
}

func (s *Server) handleDyLiveList(w http.ResponseWriter, r *http.Request) {
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	reset := r.URL.Query().Get("reset") == "1"
	items, err := s.pagers.nextVideos("live:list", reset, func() dy.Pager[dy.Video] {
		return cli.LiveRooms()
	})
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items": mapDyVideos(items),
	})
}

func (s *Server) handleDyLivePlay(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeError(w, http.StatusMethodNotAllowed, errors.New("method not allowed"))
		return
	}
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	var req struct {
		WebRID string `json:"webRid"`
	}
	if err := decodeJSON(r, &req); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	req.WebRID = strings.TrimSpace(req.WebRID)
	if req.WebRID == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing webRid"))
		return
	}
	v, err := cli.LiveRoom(r.Context(), req.WebRID)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	if v.Live == nil {
		writeError(w, http.StatusBadGateway, errors.New("no live stream"))
		return
	}
	src := v.Live.HLS
	if src == "" && len(v.Live.Streams) > 0 {
		if v.Live.Streams[0].URL != "" {
			src = v.Live.Streams[0].URL
		} else {
			src = v.Live.Streams[0].FLV
		}
	}
	if src == "" {
		writeError(w, http.StatusBadGateway, errors.New("no playable live stream url"))
		return
	}
	opts := media.StreamOptions{
		Headers: map[string]string{
			"Referer":    "https://live.douyin.com/" + req.WebRID,
			"User-Agent": douyinChromeUA,
		},
	}
	routeID, proxyURL, err := s.streams.register(r.Context(), src, opts, false)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	mapped := mapDyVideos([]dy.Video{v})
	writeJSON(w, http.StatusOK, map[string]any{
		"routeId":  routeID,
		"proxyUrl": proxyURL,
		"video":    mapped[0],
	})
}

func (s *Server) handleDyUser(w http.ResponseWriter, r *http.Request) {
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	secUID := strings.TrimSpace(r.URL.Query().Get("secUid"))
	if secUID == "" {
		writeError(w, http.StatusBadRequest, errors.New("missing secUid"))
		return
	}
	reset := r.URL.Query().Get("reset") == "1"
	profile, err := cli.Profile(secUID)
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	posts, err := s.pagers.nextVideos("user:"+secUID, reset, func() dy.Pager[dy.Video] {
		return cli.Posts(secUID)
	})
	if err != nil {
		writeError(w, http.StatusBadGateway, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"user": map[string]any{
			"id":        profile.ID,
			"name":      profile.Name,
			"signature": profile.Signature,
			"avatar":    profile.Avatar,
			"following": profile.Following,
			"followers": profile.Followers,
			"liked":     profile.Liked,
			"works":     profile.Works,
		},
		"items": mapDyVideos(posts),
	})
}

func (s *Server) handleDySelf(w http.ResponseWriter, r *http.Request) {
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	u, err := cli.Self()
	if err != nil {
		writeJSON(w, http.StatusOK, map[string]any{
			"loggedIn": false,
			"error":    err.Error(),
		})
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"loggedIn": true,
		"user": map[string]any{
			"id":        u.ID,
			"uid":       u.UID,
			"name":      u.Name,
			"signature": u.Signature,
			"avatar":    u.Avatar,
			"following": u.Following,
			"followers": u.Followers,
			"liked":     u.Liked,
			"works":     u.Works,
		},
	})
}

func (s *Server) handleDyCookies(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeError(w, http.StatusMethodNotAllowed, errors.New("method not allowed"))
		return
	}
	cli, err := s.getDy()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	var req struct {
		CookieString string      `json:"cookieString"`
		Cookies      []dy.Cookie `json:"cookies"`
	}
	if err := decodeJSON(r, &req); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	cookies := req.Cookies
	if len(cookies) == 0 && strings.TrimSpace(req.CookieString) != "" {
		for _, part := range strings.Split(req.CookieString, ";") {
			part = strings.TrimSpace(part)
			if part == "" {
				continue
			}
			k, v, ok := strings.Cut(part, "=")
			if !ok {
				continue
			}
			k = strings.TrimSpace(k)
			v = strings.TrimSpace(v)
			if k != "" {
				cookies = append(cookies, dy.Cookie{
					Name:   k,
					Value:  v,
					Domain: ".douyin.com",
					Path:   "/",
				})
			}
		}
	}
	if len(cookies) == 0 {
		writeError(w, http.StatusBadRequest, errors.New("no cookies provided"))
		return
	}
	if err := cli.SaveCookies(cookies); err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	_ = cli.ReloadCookies()
	u, err := cli.Self()
	if err != nil {
		writeJSON(w, http.StatusOK, map[string]any{
			"saved":    true,
			"loggedIn": dy.LoggedIn(cookies),
			"error":    err.Error(),
		})
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"saved":    true,
		"loggedIn": true,
		"user": map[string]any{
			"id":     u.ID,
			"uid":    u.UID,
			"name":   u.Name,
			"avatar": u.Avatar,
		},
	})
}
