(ns frontend-tests.geometry-capture-test
  (:require
   [app.common.export-geometry :as eg]
   [app.common.geom.matrix :as gmt]
   [app.common.geom.shapes.bounds :as gsb]
   [app.common.types.page :as ctp]
   [app.common.types.shape :as cts]
   [app.common.uuid :as uuid]
   [app.main.render :as render]
   [cljs.test :as t]))

(defn- scene [rotation]
  (let [board-id (uuid/next) object-id (uuid/next)
        board (cts/setup-shape {:id board-id :type :frame :x 100 :y -40 :width 5000 :height 6000
                                :parent-id uuid/zero :frame-id uuid/zero :shapes [object-id]})
        object (cts/setup-shape {:id object-id :type :rect :x 131 :y -8 :width 4494 :height 5100
                                 :parent-id board-id :frame-id board-id :rotation rotation
                                 :transform (gmt/rotate-matrix rotation)
                                 :transform-inverse (gmt/rotate-matrix (- rotation))
                                 :strokes [{:stroke-width 4 :stroke-alignment :outer}]})
        page (update (ctp/make-empty-page {}) :objects assoc board-id board object-id object)
        capture (eg/source-capture {:file-id (uuid/next) :page-id (:id page) :object-id object-id
                                    :board-id board-id :revn 17 :vern 4 :objects (:objects page)})]
    {:object-id object-id :capture capture
     :page (assoc page :objects {object-id object} :geometry-capture capture)}))

(t/deftest renderer-uses-the-pre-prune-source-and-actual-margin-bounds
  (let [{:keys [object-id page capture]} (scene 0)
        bundle (render/prepare-render-page page object-id true)
        object (get (:objects bundle) object-id)
        bounds (gsb/get-object-bounds (:objects bundle) object {:ignore-margin? false})
        stamp (render/object-geometry-capture (:geometry-capture bundle) object bounds
                                              "-6 -6 4506 5112" "4506" "5112" 1)]
    (t/is (= capture (:geometry-capture bundle)))
    (t/is (= 131 (get-in stamp [:print-area :x])))
    (t/is (= {:x -131 :y 8} (get-in stamp [:render :origin-shift])))
    (t/is (= {:x -6 :y -6 :width 4506 :height 5112} (get-in stamp [:render :bounds])))
    (t/is (= 17 (get-in stamp [:source :revn])))
    (t/is (false? (get-in stamp [:clipping 0 :applied])))))

(t/deftest rotated-source-keeps-original-rotation-after-origin-adaptation
  (let [{:keys [object-id page]} (scene 90)
        bundle (render/prepare-render-page page object-id true)
        object (get (:objects bundle) object-id)
        bounds (gsb/get-object-bounds (:objects bundle) object {:ignore-margin? false})
        stamp (render/object-geometry-capture (:geometry-capture bundle) object bounds
                                              (render/format-viewbox bounds) (str (:width bounds)) (str (:height bounds)) 0.5)]
    (t/is (= 90 (get-in stamp [:print-area :rotation])))
    (t/is (= 0.5 (get-in stamp [:render :scale])))
    (t/is (= (:width bounds) (get-in stamp [:render :bounds :width])))
    (t/is (> (:width bounds) 5100))))

(t/deftest missing-or-wrong-object-evidence-fails-before-a-capture-is-rendered
  (let [{:keys [object-id page capture]} (scene 0)
        object (get-in page [:objects object-id])]
    (t/is (thrown? js/Error (render/prepare-render-page (dissoc page :geometry-capture) object-id true)))
    (t/is (thrown? js/Error (render/object-geometry-capture
                             (assoc-in capture [:source :object-id] (uuid/next)) object
                             {:x 0 :y 0 :width 1 :height 1} "0 0 1 1" "1" "1" 1)))
    (t/is (nil? (render/object-geometry-capture nil object nil nil nil nil nil)))))
