(ns common-tests.export-geometry-fixture
  "Generate a synthetic contract fixture with native geometry and matching PNG bytes."
  (:require
   [app.common.export-geometry :as eg]
   [app.common.geom.point :as gpt]
   [app.common.geom.shapes :as gsh]
   [app.common.geom.shapes.bounds :as gsb]
   [app.common.types.page :as ctp]
   [app.common.types.shape :as cts]
   [app.common.uuid :as uuid]
   [clojure.data.json :as json]
   [clojure.string :as str]
   [clojure.walk :as walk])
  (:import [java.nio.file Files]
           [java.security MessageDigest]
           [javax.imageio ImageIO]))

(defn fixture []
  (let [png (java.io.File. "../docs/technical-guide/geometry-capture-fixture.png")
        bytes (Files/readAllBytes (.toPath png))
        image (ImageIO/read png)
        width (.getWidth image) height (.getHeight image)
        file-id (uuid/parse "11111111-1111-4111-8111-111111111111")
        page-id (uuid/parse "22222222-2222-4222-8222-222222222222")
        object-id (uuid/parse "33333333-3333-4333-8333-333333333333")
        board-id (uuid/parse "44444444-4444-4444-8444-444444444444")
        board (cts/setup-shape {:id board-id :type :frame :x 10 :y 20 :width 400 :height 300
                                :parent-id uuid/zero :frame-id uuid/zero :shapes [object-id]})
        object (cts/setup-shape {:id object-id :type :rect :x 31 :y 52 :width width :height height
                                 :parent-id board-id :frame-id board-id :strokes []
                                 :fills [{:fill-color "#ff0000" :fill-opacity 1}]})
        page (-> (ctp/make-empty-page {:id page-id})
                 (assoc-in [:objects uuid/zero :shapes] [board-id])
                 (update :objects assoc board-id board object-id object))
        source (eg/source-capture {:file-id file-id :page-id page-id :object-id object-id
                                   :board-id board-id :revn 17 :vern 4 :objects (:objects page)})
        adapted (gsh/absolute-move object (gpt/point 0 0))
        bounds (gsb/get-object-bounds {object-id adapted} adapted {:ignore-margin? false})
        capture (eg/attach-render source
                                  {:bounds (select-keys bounds [:x :y :width :height])
                                   :viewbox (str/join " " (map #(str (long (get bounds %))) [:x :y :width :height]))
                                   :origin-shift {:x -31 :y -52} :css-width (str width) :css-height (str height)
                                   :css-rect {:x 0 :y 0 :width width :height height} :device-scale 1 :scale 1})
        digest (.digest (MessageDigest/getInstance "SHA-256") bytes)]
    (eg/attach-raster capture {:sha256 (apply str (map #(format "%02x" (bit-and % 255)) digest))
                               :byte-length (alength bytes) :pixel-width width :pixel-height height :format :png})))

(defn wire-fixture []
  (walk/postwalk (fn [value]
                   (cond (uuid? value) (str value)
                         (record? value) (into {} value)
                         :else value))
                 (fixture)))

(defn -main [& _]
  (spit "../docs/technical-guide/geometry-capture-fixture.json" (str (json/write-str (wire-fixture)) "\n")))
