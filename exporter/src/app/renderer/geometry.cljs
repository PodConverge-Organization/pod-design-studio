;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.

(ns app.renderer.geometry
  "Evidence from the same SVG node and screenshot, without a second scene read."
  (:require
   ["node:crypto" :as crypto]
   [app.browser :as bw]
   [app.common.exceptions :as ex]
   [app.common.export-geometry :as eg]
   [app.common.json :as json]
   [app.common.math :as mth]
   [promesa.core :as p]))

(defn- fail! [code]
  (ex/raise :type :validation :code code :hint (name code)))

(defn read-node-evidence
  [node]
  ;; This function is serialized by Playwright. Its browser body must not use
  ;; CLJS runtime helpers or close over exporter state.
  (->> (bw/eval! node (fn [element]
                       (let [rect (.getBoundingClientRect element)]
                         #js {:capture (.getAttribute element "data-geometry-capture")
                              :cssRect #js {:x (.-x rect) :y (.-y rect)
                                            :width (.-width rect) :height (.-height rect)}
                              :deviceScale js/window.devicePixelRatio})))
      (p/fmap (fn [value]
                (let [result (json/->clj value)]
                  (when-not (and (string? (:capture result))
                                 (<= 1 (count (:capture result)) 1048576))
                    (fail! :geometry-capture-evidence-missing))
                  result)))))

(defn- png-dimensions [^js buffer]
  (when (and (>= (.-length buffer) 33)
             (= "89504e470d0a1a0a" (.toString (.subarray buffer 0 8) "hex"))
             (= 13 (.readUInt32BE buffer 8))
             (= "IHDR" (.toString (.subarray buffer 12 16) "ascii")))
    {:pixel-width (.readUInt32BE buffer 16)
     :pixel-height (.readUInt32BE buffer 20)}))

(defn- jpeg-dimensions [^js buffer]
  (when (and (>= (.-length buffer) 4)
             (= 255 (aget buffer 0)) (= 216 (aget buffer 1)))
    (loop [offset 2]
      (when (< (+ offset 3) (.-length buffer))
        (when (= 255 (aget buffer offset))
          (let [marker (aget buffer (inc offset))]
            (cond
              (= marker 255) (recur (inc offset))
              (contains? #{217 218} marker) nil
              (contains? #{1 208 209 210 211 212 213 214 215} marker)
              (recur (+ offset 2))
              :else
              (let [length (.readUInt16BE buffer (+ offset 2))
                    end (+ offset 2 length)]
                (when (and (>= length 2) (<= end (.-length buffer)))
                  (if (contains? #{192 193 194 195 197 198 199 201 202 203 205 206 207} marker)
                    (when (>= length 8)
                      {:pixel-width (.readUInt16BE buffer (+ offset 7))
                       :pixel-height (.readUInt16BE buffer (+ offset 5))})
                    (recur end)))))))))))

(defn raster-facts
  "Read encoded dimensions and digest from the exact screenshot Buffer."
  [buffer type]
  (let [dimensions (case type
                     :png (png-dimensions buffer)
                     :jpeg (jpeg-dimensions buffer)
                     nil)]
    (when-not (and dimensions (pos? (:pixel-width dimensions)) (pos? (:pixel-height dimensions)))
      (fail! :geometry-capture-raster-invalid))
    (assoc dimensions
           :sha256 (.digest (.update (.createHash crypto "sha256") buffer) "hex")
           :byte-length (.-length buffer)
           :format type)))

(defn bind-capture
  [evidence bytes type scale source]
  (let [capture (json/decode (:capture evidence))
        actual-source (:source capture)
        render (:render capture)
        rect (:css-rect evidence)
        device-scale (:device-scale evidence)
        facts (raster-facts bytes type)]
    (when-not (and (= eg/schema-version (:schema-version capture))
                   (= eg/renderer (:renderer render))
                   (= source (select-keys actual-source (keys source)))
                   (number? scale) (mth/finite? scale) (pos? scale)
                   (= scale (:scale render) device-scale)
                   (every? #(and (number? %) (mth/finite? %))
                           (map rect [:x :y :width :height]))
                   (pos? (:width rect)) (pos? (:height rect))
                   ;; Chromium rounds the element clip to physical pixels. Keep
                   ;; its DOM rectangle, and reject dimensions outside that rounding.
                   (<= (mth/abs (- (:pixel-width facts) (* scale (:width rect)))) 1)
                   (<= (mth/abs (- (:pixel-height facts) (* scale (:height rect)))) 1))
      (fail! :geometry-capture-render-mismatch))
    (let [capture (eg/attach-raster
                   (assoc capture :render (assoc render :css-rect rect :device-scale device-scale))
                   facts)]
      (when-not capture (fail! :geometry-capture-evidence-missing))
      (json/encode capture :key-fn #(if (keyword? %) (name %) (str %))))))

(defn capture!
  "The callback returns Playwright's exact Buffer (also written to its path).
  A changed scene stamp or DOM rectangle invalidates the entire export."
  [node type scale source screenshot]
  (p/let [before (read-node-evidence node)
          bytes (screenshot)
          after (read-node-evidence node)]
    (when-not (= before after)
      (fail! :geometry-capture-evidence-changed))
    (bind-capture before bytes type scale source)))
