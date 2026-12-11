;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.

(ns app.common.export-geometry
  "The deliberately small, versioned evidence contract for SCRUM-981."
  (:require
   [app.common.math :as mth]
   [app.common.uuid :as uuid]))

(def schema-version 1)
(def renderer "penpot-svg-object-bounds-v1")

(def ^:private required-geometry-keys
  [:x :y :width :height :selrect :points :transform :transform-inverse :rotation])

(def ^:private optional-geometry-keys [:flip-x :flip-y])

(defn- finite-number? [value]
  (and (number? value) (mth/finite? value)))

(defn- finite-point? [point]
  (and (map? point)
       (finite-number? (:x point))
       (finite-number? (:y point))))

(defn- finite-rect? [rect]
  (and (map? rect)
       (every? #(finite-number? (get rect %)) [:x :y :width :height])))

(defn- finite-matrix? [matrix]
  ;; Matrices serialize as native a/b/c/d/e/f maps, never as consumer-invented arrays.
  (and (map? matrix)
       (every? #(finite-number? (get matrix %)) [:a :b :c :d :e :f])))

(defn geometry
  "Return only raw geometry required by the capture contract, or nil.
  We intentionally do not manufacture identity transforms/default rotation."
  [shape]
  (when (and (map? shape)
             (uuid? (:id shape))
             (every? #(contains? shape %) required-geometry-keys)
             (every? #(finite-number? (get shape %)) [:x :y :width :height :rotation])
             (finite-rect? (:selrect shape))
             (pos? (:width shape)) (pos? (:height shape))
             (and (vector? (:points shape)) (= 4 (count (:points shape)))
                  (every? finite-point? (:points shape)))
             (finite-matrix? (:transform shape))
             (finite-matrix? (:transform-inverse shape)))
    (select-keys shape (into required-geometry-keys optional-geometry-keys))))

(defn ancestry
  "Returns selected-shape-first ancestry.  Nil is an invalid/missing/cyclic tree."
  [objects object-id]
  (loop [result [] seen #{} id object-id]
    (cond
      (nil? id) result
      ;; Native pages have a real zero root whose parent is itself.  It is the
      ;; terminating sentinel, not a corrupt cycle.
      (= id uuid/zero) (when-let [root (get objects id)] (conj result root))
      (contains? seen id) nil
      :else
      (when-let [shape (get objects id)]
        (when (uuid? (:parent-id shape))
          (recur (conj result shape) (conj seen id) (:parent-id shape)))))))

(defn clipping
  [shapes scope]
  (mapv (fn [shape]
          {:id (:id shape)
           :scope scope
           :show-content (:show-content shape)
           :masked-group (:masked-group shape)
           :type (:type shape)})
        shapes))

(defn source-capture
  "Construct pre-prune source evidence.  Returns nil when evidence is incomplete.
  The selected object is the print-area: its geometry is what the requested
  single-object raster represents."
  [{:keys [file-id page-id object-id board-id revn vern objects]}]
  (let [object    (get objects object-id)
        board     (get objects board-id)
        ancestors (ancestry objects object-id)
        subtree   (when object
                    (loop [ids [object-id] seen #{} result []]
                      (if-let [id (first ids)]
                        (if (contains? seen id)
                          nil
                          (when-let [shape (get objects id)]
                            (recur (into (vec (rest ids)) (:shapes shape))
                                   (conj seen id)
                                   (conj result shape))))
                        result)))]
    (when (and (uuid? file-id) (uuid? page-id) (uuid? object-id) (uuid? board-id)
               (integer? revn) (not (neg? revn))
               (integer? vern) (not (neg? vern))
               (not= object-id board-id) (not= board-id uuid/zero)
               (= :frame (:type board)) object board ancestors subtree
               (some #(= board-id (:id %)) ancestors)
               (geometry board) (geometry object) (every? geometry ancestors)
               (every? #(uuid? (:id %)) subtree))
      {:schema-version schema-version
       :source {:file-id file-id :page-id page-id :object-id object-id :board-id board-id
                :revn revn :vern vern}
       :board (geometry board)
       :print-area (geometry object)
       :ancestors (mapv (fn [shape]
                          {:id (:id shape) :parent-id (:parent-id shape)
                           :geometry (geometry shape)})
                        ancestors)
       :clipping (into [{:scope :ancestor-board
                         :board-id board-id
                         :applied false
                         :reason "page-space ancestor clipping is not applied after pruning"}]
                       (concat (clipping ancestors :ancestor)
                               (clipping subtree :exported-subtree)))})))

(defn attach-render
  [capture {:keys [bounds viewbox origin-shift css-width css-height scale css-rect device-scale]}]
  (when (and capture (finite-rect? bounds) (string? viewbox)
             (finite-point? origin-shift) (string? css-width) (string? css-height)
             (finite-number? scale)
             (or (nil? css-rect) (finite-rect? css-rect))
             (or (nil? device-scale) (finite-number? device-scale)))
    (assoc capture :render (cond-> {:renderer renderer
                                    :bounds bounds
                                    :viewbox viewbox
                                    :origin-shift origin-shift
                                    :css-width css-width
                                    :css-height css-height
                                    :scale scale}
                             css-rect (assoc :css-rect css-rect)
                             device-scale (assoc :device-scale device-scale)))))

(defn attach-raster
  [capture {:keys [sha256 byte-length pixel-width pixel-height format]}]
  (when (and capture (finite-rect? (get-in capture [:render :css-rect]))
             (finite-number? (get-in capture [:render :device-scale]))
             (string? sha256) (re-matches #"[0-9a-f]{64}" sha256)
             (integer? byte-length) (pos? byte-length)
             (integer? pixel-width) (pos? pixel-width)
             (integer? pixel-height) (pos? pixel-height) (contains? #{:png :jpeg} format))
    (assoc capture :render (assoc (:render capture)
                                  :pixel-width pixel-width
                                  :pixel-height pixel-height
                                  :format format)
           :raster {:sha256 sha256 :byte-length byte-length})))
