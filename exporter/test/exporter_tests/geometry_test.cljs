(ns exporter-tests.geometry-test
  (:require
   ["node:buffer" :refer [Buffer]]
   ["node:fs" :as fs]
   [app.common.json :as json]
   [app.common.uuid :as uuid]
   [app.handlers.export-shapes :as handler]
   [app.handlers.resources :as resources]
   [app.renderer :as renderer]
   [app.renderer.bitmap :as bitmap]
   [app.renderer.geometry :as geometry]
   [app.util.shell :as shell]
   [cljs.test :as t]
   [promesa.core :as p]))

(defn fixture []
  (json/decode (.readFileSync fs "../docs/technical-guide/geometry-capture-fixture.json" "utf8")))

(defn png [] (.readFileSync fs "../docs/technical-guide/geometry-capture-fixture.png"))

(defn evidence []
  (let [capture (fixture)]
    {:capture (json/encode (-> capture (dissoc :raster)
                               (update :render dissoc :pixel-width :pixel-height :format :css-rect :device-scale))
                           :key-fn name)
     :css-rect (get-in capture [:render :css-rect])
     :device-scale (get-in capture [:render :device-scale])}))

(defn source [] (select-keys (:source (fixture)) [:file-id :page-id :object-id :board-id]))

(defn node [state]
  #js {:evaluate (fn [_] (p/resolved (json/->js @state)))})

(t/deftest binds-the-exact-raster-buffer-to-the-unchanged-node-and-source
  (t/async done
    (let [state (atom (evidence))]
      (-> (geometry/capture! (node state) :png 1 (source) #(p/resolved (png)))
          (p/then (fn [result]
                    (let [capture (json/decode result)]
                      (t/is (= (:raster (fixture)) (:raster capture)))
                      (t/is (= (:source (fixture)) (:source capture)))
                      (t/is (= 1 (get-in capture [:render :pixel-width])))
                      (t/is (= (:board (fixture)) (:board capture))))))
          (p/catch (fn [error] (t/is false (str error))))
          (p/finally done)))))

(t/deftest revision-change-with-identical-pixels-invalidates-capture
  (t/async done
    (let [state (atom (evidence))
          screenshot (fn []
                       (swap! state update :capture #(json/encode (assoc-in (json/decode %) [:source :revn] 18) :key-fn name))
                       (p/resolved (png)))]
      (-> (geometry/capture! (node state) :png 1 (source) screenshot)
          (p/then (fn [_] (t/is false "changed source must fail")))
          (p/catch (fn [error] (t/is (= :geometry-capture-evidence-changed (:code (ex-data error))))))
          (p/finally done)))))

(t/deftest rejects-missing-node-evidence-before-screenshot
  (t/async done
    (let [called (atom false)]
      (-> (geometry/capture! (node (atom {:capture nil})) :png 1 (source)
                             #(do (reset! called true) (p/resolved (png))))
          (p/then (fn [_] (t/is false "missing evidence must fail")))
          (p/catch (fn [error]
                     (t/is (= :geometry-capture-evidence-missing (:code (ex-data error))))
                     (t/is (false? @called))))
          (p/finally done)))))

(t/deftest rejects-source-scale-and-dimension-mismatches
  (t/is (thrown? js/Error (geometry/bind-capture (evidence) (png) :png 1
                                                 (assoc (source) :board-id (str (uuid/next))))))
  (t/is (thrown? js/Error (geometry/bind-capture (evidence) (png) :png 0.5 (source))))
  (t/is (thrown? js/Error (geometry/bind-capture (assoc-in (evidence) [:css-rect :width] 46)
                                                 (png) :png 1 (source)))))

(t/deftest jpeg-and-png-encoded-dimensions-are-decoded-without-css-inference
  (let [jpeg (.readFileSync fs "test/exporter_tests/fixture.jpg")]
    (t/is (= 1 (:pixel-width (geometry/raster-facts jpeg :jpeg))))
    (t/is (= 1 (:pixel-height (geometry/raster-facts jpeg :jpeg))))
    (t/is (= 1 (:pixel-width (geometry/raster-facts (png) :png))))
    (t/is (thrown? js/Error (geometry/raster-facts (png) :jpeg)))
    (t/is (thrown? js/Error (geometry/raster-facts (.from Buffer "invalid") :png)))))

(t/deftest capture-uses-a-single-object-render-route-and-default-batching-is-unchanged
  (let [id (uuid/next) board-id (uuid/next)
        params {:objects [{:id id}] :scale 0.5 :file-id (uuid/next) :page-id (uuid/next)}]
    (t/is (= [id] (:object-id (bitmap/export-query params))))
    (t/is (not (contains? (bitmap/export-query params) :capture-geometry)))
    (t/is (= id (:object-id (bitmap/export-query (assoc params :capture-geometry 1 :geometry-board-id board-id)))))))

(defn request [capture?]
  (cond-> {:exports [{:file-id (uuid/next) :page-id (uuid/next) :object-id (uuid/next)
                      :type :png :suffix "" :name "synthetic" :scale 1}]
           :profile-id (uuid/next) :wait true}
    capture? (assoc :capture-geometry 1 :geometry-board-id (uuid/next))))

(defn run-handler [params capture uploads]
  ;; render invokes its callback immediately; upload is captured in the handler's
  ;; partial before with-redefs ends, so no global stub survives this call.
  (with-redefs [resources/create (fn [_ _] {:id "synthetic" :path "/tmp/synthetic"})
                renderer/render (fn [_ callback]
                                  (callback {:path "/tmp/synthetic-raster" :geometry-capture capture})
                                  (p/resolved nil))
                shell/move! (fn [_ _] (p/resolved nil))
                resources/upload-resource (fn [_ resource]
                                            (swap! uploads conj resource)
                                            (p/resolved (assoc resource :uri "https://example.invalid/synthetic")))]
    (handler/handler {} params)))

(t/deftest single-export-response-retains-the-capture-through-upload
  (t/async done
    (let [uploads (atom []) record (json/encode (fixture) :key-fn name)]
      (-> (run-handler (request true) record uploads)
          (p/then (fn [response]
                    (t/is (= record (get-in response [:response/body :geometry-capture])))
                    (t/is (= record (:geometry-capture (first @uploads))))
                    (t/is (nil? (get-in response [:response/body :path])))))
          (p/catch (fn [error] (t/is false (str error))))
          (p/finally done)))))

(t/deftest missing-callback-evidence-cannot-upload-an-unbound-resource
  (t/async done
    (let [uploads (atom [])]
      (-> (run-handler (request true) nil uploads)
          (p/then (fn [_] (t/is false "unbound resource must fail")))
          (p/catch (fn [_] (t/is (empty? @uploads))))
          (p/finally done)))))

(t/deftest ordinary-single-export-needs-no-capture
  (t/async done
    (let [uploads (atom [])]
      (-> (run-handler (request false) nil uploads)
          (p/then (fn [response]
                    (t/is (= 1 (count @uploads)))
                    (t/is (not (contains? (:response/body response) :geometry-capture)))))
          (p/catch (fn [error] (t/is false (str error))))
          (p/finally done)))))

(t/deftest unsupported-capture-modes-fail-before-render-or-upload
  (doseq [params [(assoc (request true) :is-wasm true)
                  (assoc (request true) :force-multiple true)
                  (assoc (request true) :skip-children true)
                  (assoc (request true) :capture-geometry 2)
                  (dissoc (request true) :geometry-board-id)
                  (assoc-in (request true) [:exports 0 :type] :svg)]]
    (t/is (thrown? js/Error (handler/handler {} params)))))
