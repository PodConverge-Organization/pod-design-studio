;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.

(ns common-tests.export-geometry-test
  (:require
   #?(:clj [clojure.data.json :as json])
   #?(:clj [common-tests.export-geometry-fixture :as fixture])
   [app.common.export-geometry :as eg]
   [app.common.geom.point :as gpt]
   [app.common.geom.shapes :as gsh]
   [app.common.types.page :as ctp]
   [app.common.types.shape :as cts]
   [app.common.uuid :as uuid]
   [clojure.test :as t]))

(defn- native-scene []
  (let [board-id  (uuid/next)
        object-id (uuid/next)
        board     (cts/setup-shape {:id board-id :type :frame :parent-id uuid/zero
                                    :frame-id uuid/zero :x 10 :y 20 :width 400 :height 300
                                    :shapes [object-id]})
        object    (-> (cts/setup-shape {:id object-id :type :rect :parent-id board-id
                                        :frame-id board-id :x 30 :y 50 :width 40 :height 60})
                      (gsh/absolute-move (gpt/point 31 52)))
        page      (ctp/make-empty-page {})]
    {:board-id board-id
     :object-id object-id
     :objects (assoc (:objects page) board-id board object-id object)}))

(defn- capture [scene]
  (eg/source-capture (assoc scene
                            :file-id (uuid/next)
                            :page-id (uuid/next)
                            :revn 17
                            :vern 4)))

(t/deftest source-capture-accepts-native-root-and-optional-flips
  (let [{:keys [objects object-id] :as scene} (native-scene)
        result (capture scene)]
    (t/is (some? result))
    (t/is (= uuid/zero (get-in result [:ancestors 2 :id])))
    (t/is (= (select-keys (get objects object-id) [:flip-x :flip-y])
             (select-keys (:print-area result) [:flip-x :flip-y])))
    (t/is (= 31 (get-in result [:print-area :x])))
    (t/is (= 4 (count (get-in result [:print-area :points]))))))

(t/deftest source-capture-rejects-broken-ancestry-and-invalid-geometry
  (let [{:keys [objects object-id board-id] :as scene} (native-scene)
        broken (assoc-in scene [:objects object-id :parent-id] (uuid/next))
        cyclic (assoc-in scene [:objects board-id :parent-id] object-id)
        invalid (assoc-in scene [:objects object-id :transform :e] ##NaN)]
    (t/is (nil? (capture broken)))
    (t/is (nil? (capture cyclic)))
    (t/is (nil? (capture invalid)))
    (t/is (nil? (eg/source-capture (assoc scene :file-id (uuid/next) :page-id (uuid/next)
                                          :revn -1 :vern 4))))))

(t/deftest source-capture-requires-the-selected-board-ancestor
  (let [{:keys [board-id] :as scene} (native-scene)]
    (t/is (nil? (capture (assoc scene :board-id (uuid/next)))))
    (t/is (some? (capture (assoc scene :board-id board-id))))))

#?(:clj
   (t/deftest checked-in-fixture-is-generated-from-native-scene-and-real-raster
     (t/is (= (json/read-str (slurp "../docs/technical-guide/geometry-capture-fixture.json"))
              (json/read-str (json/write-str (fixture/wire-fixture)))))))
